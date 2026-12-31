package com.setupsworks.marunthagam.modules.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender.OutgoingEmail;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * /platform/onboarding (PLT-28) on PostgreSQL 17: stages, stuck days, trial days, helpers, the funnel and reminders.
 * A business never reaches it, and staff see no owner address. Synthetic data only; the funnel ends at 2 bills here.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=onb-terms",
        "meno.rate-limit.enabled=false",
        "meno.platform.onboarding.first-bills=2",
        "meno.platform.bootstrap.email=onb@platform.test",
        "meno.platform.bootstrap.full-name=Onboarding Person",
        "meno.platform.bootstrap.password=platform-pass-123"
})
@AutoConfigureMockMvc
class OnboardingPipelineIntegrationTest {

    private static final String BASE = "/api/v1/platform/onboarding";
    private static final String CALLS = "/api/v1/platform/onboarding/calls";

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @MockitoBean
    EmailSender emails;

    private String staff;

    @BeforeEach
    void signIn() throws Exception {
        when(emails.enabled()).thenReturn(true);
        staff = "Bearer " + JsonPath.read(send(post("/api/v1/platform/auth/login"), null,
                "{\"email\":\"onb@platform.test\",\"password\":\"platform-pass-123\"}").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    @Test
    void aBusinessMovesThroughTheStagesToItsFirstBills() throws Exception {
        SignedUp a = signUp("onba");
        expectStage(a, "VERIFY");

        // A confirmed mobile lets the owner start; the first step still to do is the stage.
        system("update app_user set mobile_verified_at = now() where id = ?", a.userId());
        expectStage(a, "BUSINESS");
        done(a, "BUSINESS");
        expectStage(a, "COMPANY");

        // Every step done, but an unconfirmed email blocks go-live.
        for (String step : List.of("COMPANY", "LICENCES", "BRANCHES", "BOOKS", "CONFIGURATION")) {
            done(a, step);
        }
        expectStage(a, "VERIFY");
        system("update app_user set email_verified_at = now() where id = ?", a.userId());
        expectStage(a, "GO_LIVE").andExpect(jsonPath("$.items[0].stepsDone").value(6))
                .andExpect(jsonPath("$.items[0].stepsTotal").value(6));

        system("update tenant set go_live_at = now(), go_live_date = current_date where id = ?", a.tenantId());
        expectStage(a, "LIVE");
        bills(a, 2);
        // Finished: gone from the default list, found under its own stage.
        list("q=" + code(a)).andExpect(jsonPath("$.totalItems").value(0));
        list("q=" + code(a) + "&stage=FIRST_BILLS").andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].bills").value(2));
    }

    @Test
    void theOverviewCountsStagesStuckBusinessesAndTheFunnel() throws Exception {
        String before = overview();
        SignedUp a = signUp("onbb");
        SignedUp old = signUp("onbc");
        system("update tenant set created_at = now() - interval '10 days' where id = ?", old.tenantId());
        SignedUp suspended = signUp("onbd");
        system("update tenant set status = 'SUSPENDED', suspended_at = now(), suspension_reason = 'Test' where id = ?",
                suspended.tenantId());

        String after = overview();
        assertThat(number(after, "$.stages[0].businesses") - number(before, "$.stages[0].businesses")).isEqualTo(2);
        assertThat(number(after, "$.stuck") - number(before, "$.stuck")).isEqualTo(1);
        // The suspended business did sign up, so the funnel counts it.
        assertThat(number(after, "$.funnel.steps[0].businesses") - number(before, "$.funnel.steps[0].businesses")).isEqualTo(3);
        assertThat((List<?>) JsonPath.read(after, "$.funnel.steps[*].code"))
                .isEqualTo(List.of("SIGNED_UP", "VERIFIED", "LIVE", "FIRST_BILLS"));

        list("stuck=true&q=" + code(old)).andExpect(jsonPath("$.items[0].daysInStage").value(10))
                .andExpect(jsonPath("$.items[0].stuck").value(true));
        list("stuck=true&q=" + code(a)).andExpect(jsonPath("$.totalItems").value(0));
        list("q=" + code(suspended)).andExpect(jsonPath("$.totalItems").value(0));
        send(get(BASE + "/overview?days=12"), staff, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PLATFORM_ONBOARDING_PERIOD_INVALID"));
        send(get(BASE + "/businesses?stage=NOPE"), staff, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PLATFORM_ONBOARDING_STAGE_INVALID"));
    }

    @Test
    void staffArrangeAndFinishASetUpCall() throws Exception {
        SignedUp a = signUp("onbcall");
        String today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString();
        String help = "/api/v1/onboarding/help";
        send(post(help + "/call-requests"), a.bearer(), "{\"preferredDate\":\"" + today + "\",\"window\":\"MORNING\",\"phone\":\"9876543210\",\"note\":\"After lunch\"}")
                .andExpect(status().isCreated());
        String calls = send(get(CALLS + "?size=100"), staff, null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String mine = "$.items[?(@.businessId=='" + a.tenantId() + "')]";
        String id = ((List<String>) JsonPath.read(calls, mine + ".id")).getFirst();
        assertThat((List<String>) JsonPath.read(calls, mine + ".phone")).containsExactly("+919876543210");
        // A business can neither see nor arrange calls.
        send(get(CALLS + ""), a.bearer(), null).andExpect(status().is4xxClientError());

        String helper = JsonPath.read(overview(), "$.helpers[0].id");
        String day = java.time.LocalDate.parse(today).plusDays(2).toString();
        String body = "{\"helperId\":\"" + helper + "\",\"date\":\"%s\",\"time\":\"%s\"}";
        String url = CALLS + "/" + id;
        send(put(url + "/schedule"), staff, body.formatted(day, "15:30")).andExpect(status().isPreconditionRequired());
        send(put(url + "/schedule").header("If-Match", "\"0\""), staff, body.formatted("2020-01-01", "15:30")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PLATFORM_HELP_CALL_TIME_INVALID"));
        send(put(url + "/schedule").header("If-Match", "\"0\""), staff, body.formatted(day, "25:00")).andExpect(status().isBadRequest());
        send(put(url + "/schedule").header("If-Match", "\"9\""), staff, body.formatted(day, "15:30")).andExpect(status().isConflict());
        verify(emails, never()).send(org.mockito.ArgumentMatchers.argThat(m -> m != null && m.subject().contains("set-up call")));
        send(put(url + "/schedule").header("If-Match", "\"0\""), staff, body.formatted(day, "15:30")).andExpect(status().isOk())
                .andExpect(jsonPath("$.call.status").value("SCHEDULED")).andExpect(jsonPath("$.emailedTo").value(org.hamcrest.Matchers.containsString("***")));
        verify(emails, times(1)).send(org.mockito.ArgumentMatchers.argThat(m -> m != null && m.subject().contains("set-up call") && m.subject().contains("3:30")));

        // The owner sees who calls and when, and can't ask twice.
        send(get(help), a.bearer(), null).andExpect(jsonPath("$.callRequest.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.callRequest.helperName").value("Onboarding Person")).andExpect(jsonPath("$.callRequest.scheduledAt").value(day + "T10:00:00Z"));
        send(post(help + "/call-requests"), a.bearer(), "{\"preferredDate\":\"" + today + "\",\"window\":\"MORNING\",\"phone\":\"9876543210\"}").andExpect(status().isConflict());

        send(post(url + "/close").header("If-Match", "\"1\""), staff, "{\"outcome\":\" \"}").andExpect(status().isBadRequest());
        send(post(url + "/close").header("If-Match", "\"1\""), staff, "{\"outcome\":\"Helped with the price list\"}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DONE"));
        send(post(url + "/close").header("If-Match", "\"2\""), staff, "{\"outcome\":\"Again\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PLATFORM_HELP_CALL_CLOSED"));
        send(get(help), a.bearer(), null).andExpect(jsonPath("$.callRequest").doesNotExist());

        // One the owner cancels disappears from the staff list.
        String again = send(post(help + "/call-requests"), a.bearer(), "{\"preferredDate\":\"" + today + "\",\"window\":\"MORNING\",\"phone\":\"9876543210\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String second = JsonPath.read(again, "$.callRequest.id");
        send(put(CALLS + "/" + second + "/schedule").header("If-Match", "\"0\""), staff, body.formatted(day, "09:00")).andExpect(status().isOk());
        send(post(help + "/call-requests/" + second + "/cancel").header("If-Match", "\"1\""), a.bearer(), "").andExpect(status().isOk());
        send(put(CALLS + "/" + second + "/schedule").header("If-Match", "\"2\""), staff, body.formatted(day, "09:00")).andExpect(status().isNotFound());
    }

    @Test
    void aTrialShowsItsDaysLeft() throws Exception {
        SignedUp a = signUp("onbe");
        list("q=" + code(a)).andExpect(jsonPath("$.items[0].trialDaysLeft").doesNotExist());
        UUID plan = Uuids.v7();
        system("""
                insert into plan (id, code, name, edition, duration_months, grace_days, list_price, valid_from, created_at, updated_at)
                values (?, ?, 'Trial plan', 'RETAIL', 1, 0, 0, current_date, now(), now())""", plan, "ONB_" + System.nanoTime());
        system("""
                insert into tenant_subscription (id, tenant_id, plan_id, plan_code, plan_name, edition, grace_days, is_trial,
                    starts_on, ends_on, created_at, updated_at)
                values (?, ?, ?, 'ONB', 'Trial plan', 'RETAIL', 0, true, (now() at time zone 'Asia/Kolkata')::date - 5,
                    (now() at time zone 'Asia/Kolkata')::date + 9, now(), now())""", Uuids.v7(), a.tenantId(), plan);
        list("q=" + code(a)).andExpect(jsonPath("$.items[0].trialDaysLeft").value(9));
    }

    @Test
    void aHelperIsAssignedOnceAtATimeAndLogged() throws Exception {
        SignedUp a = signUp("onbf");
        String me = JsonPath.read(overview(), "$.helpers[0].id");
        String url = BASE + "/businesses/" + a.tenantId() + "/helper";
        String body = "{\"helperId\":\"" + me + "\"}";
        send(put(url), staff, body).andExpect(status().isPreconditionRequired());
        send(put(url).header("If-Match", "\"0\""), staff, body).andExpect(status().isOk())
                .andExpect(jsonPath("$.helperName").value("Onboarding Person")).andExpect(jsonPath("$.version").value(1));
        send(put(url).header("If-Match", "\"0\""), staff, body).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        list("helperId=" + me + "&q=" + code(a)).andExpect(jsonPath("$.totalItems").value(1));
        list("unassigned=true&q=" + code(a)).andExpect(jsonPath("$.totalItems").value(0));

        send(put(url).header("If-Match", "\"1\""), staff, "{\"helperId\":\"" + UUID.randomUUID() + "\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PLATFORM_ONBOARDING_HELPER_INVALID"));
        send(put(url).header("If-Match", "\"1\""), staff, "{\"helperId\":null}").andExpect(status().isOk())
                .andExpect(jsonPath("$.helperId").doesNotExist());
        assertThat(changes("ONBOARDING_HELPER", a)).isEqualTo(2);
        send(put(BASE + "/businesses/" + UUID.randomUUID() + "/helper").header("If-Match", "\"0\""), staff, body)
                .andExpect(status().isNotFound());
    }

    @Test
    void aReminderGoesOutOnceAndNotTooOften() throws Exception {
        SignedUp a = signUp("onbg");
        SignedUp other = signUp("onbh");
        org.mockito.Mockito.clearInvocations(emails);
        String url = BASE + "/businesses/" + a.tenantId() + "/nudges";

        String seen = send(get(url), staff, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.templates[0].template").value("VERIFY_REMINDER"))
                .andExpect(jsonPath("$.channels[0].unavailable").doesNotExist())
                .andExpect(jsonPath("$.channels[1].unavailable").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        assertThat(seen).doesNotContain(a.email()).contains("onbg Medicals").contains("/verify/").doesNotContain("{link}");

        UUID id = UUID.randomUUID();
        send(post(url), staff, nudge(id, "SETUP_REMINDER", "EMAIL")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PLATFORM_NUDGE_TEMPLATE_INVALID"));
        send(post(url), staff, nudge(id, "VERIFY_REMINDER", "FAX")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PLATFORM_NUDGE_CHANNEL_INVALID"));
        send(post(url), staff, nudge(id, "VERIFY_REMINDER", "WHATSAPP")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLATFORM_NUDGE_CHANNEL_OFF"));
        verify(emails, never()).send(any());

        send(post(url), staff, nudge(id, "VERIFY_REMINDER", "EMAIL")).andExpect(status().isOk())
                .andExpect(jsonPath("$.sentBy").value("Onboarding Person"));
        // The same click again: the first answer, no second email.
        send(post(url), staff, nudge(id, "VERIFY_REMINDER", "EMAIL")).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));
        ArgumentCaptor<OutgoingEmail> sent = ArgumentCaptor.forClass(OutgoingEmail.class);
        verify(emails, times(1)).send(sent.capture());
        assertThat(sent.getValue().to()).isEqualTo(a.email());
        assertThat(sent.getValue().text()).contains("onbg Medicals");

        send(post(url), staff, nudge(UUID.randomUUID(), "VERIFY_REMINDER", "EMAIL")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLATFORM_NUDGE_TOO_SOON"));
        send(post(BASE + "/businesses/" + other.tenantId() + "/nudges"), staff, nudge(id, "VERIFY_REMINDER", "EMAIL"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PLATFORM_NUDGE_ID_USED"));
        assertThat(changes("ONBOARDING_NUDGE", a)).isEqualTo(1);
        send(get(url), staff, null).andExpect(jsonPath("$.history.length()").value(1))
                .andExpect(jsonPath("$.nextAllowedAt").isNotEmpty());
    }

    @Test
    void onlyStaffWithThePermissionGetIn() throws Exception {
        SignedUp a = signUp("onbi");
        SignedUp b = signUp("onbj");
        String nudges = BASE + "/businesses/" + b.tenantId() + "/nudges";
        for (String path : List.of(BASE + "/overview", BASE + "/businesses", nudges)) {
            send(get(path), a.bearer(), null).andExpect(status().is4xxClientError());
            send(get(path), null, null).andExpect(status().isUnauthorized());
        }
        send(post(nudges), a.bearer(), nudge(UUID.randomUUID(), "VERIFY_REMINDER", "EMAIL"))
                .andExpect(status().is4xxClientError());
        // The database answers a business nothing, even if the API let it through.
        assertThat(TenantContext.<Integer>callAs(a.tenantId(), a.userId(), () -> jdbc.queryForObject(
                "select (select count(*) from platform_onboarding_pipeline(2)) + (select count(*) from onboarding_nudge_template)"
                        + " + (select count(*) from platform_onboarding_contact('" + b.tenantId() + "'))", Integer.class))).isZero();

        // Staff who may only look cannot assign or send.
        system("delete from platform_user_permission where permission_code = 'platform.onboarding.manage'");
        try {
            signIn();
            send(get(BASE + "/overview"), staff, null).andExpect(status().isOk());
            send(get(nudges), staff, null).andExpect(status().isForbidden());
            send(put(BASE + "/businesses/" + b.tenantId() + "/helper").header("If-Match", "\"0\""), staff, "{\"helperId\":null}")
                    .andExpect(status().isForbidden());
        } finally {
            system("insert into platform_user_permission (user_id, permission_code) select id, 'platform.onboarding.manage' from platform_user");
        }
    }

    // ---------------------------------------------------------------- helpers

    private SignedUp signUp(String label) throws Exception {
        return CrossTenantSupport.signUp(mvc, label, "onb-terms");
    }

    private String code(SignedUp who) {
        return TenantContext.callAsSystem(() -> jdbc.queryForObject("select code from tenant where id = ?", String.class, who.tenantId()));
    }

    private void system(String sql, Object... args) {
        TenantContext.runAsSystem(() -> jdbc.update(sql, args));
    }

    private void done(SignedUp who, String step) {
        system("insert into onboarding_progress (tenant_id, step, status, updated_at) values (?, ?, 'DONE', now())", who.tenantId(), step);
    }

    private int changes(String action, SignedUp who) {
        return TenantContext.callAsSystem(() -> jdbc.queryForObject(
                "select count(*) from platform_change where action = ? and subject = ?", Integer.class, action, who.tenantId().toString()));
    }

    private ResultActions expectStage(SignedUp who, String stage) throws Exception {
        return list("q=" + code(who)).andExpect(jsonPath("$.items[0].stage").value(stage));
    }

    private ResultActions list(String query) throws Exception {
        return send(get(BASE + "/businesses?" + query), staff, null).andExpect(status().isOk());
    }

    private String overview() throws Exception {
        return send(get(BASE + "/overview"), staff, null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private static int number(String json, String path) {
        return JsonPath.<Integer>read(json, path);
    }

    private static String nudge(UUID id, String template, String channel) {
        return "{\"id\":\"%s\",\"template\":\"%s\",\"channel\":\"%s\"}".formatted(id, template, channel);
    }

    private void bills(SignedUp who, int n) {
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        UUID fy = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    branch, who.tenantId(), company);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, date '2026-04-01', date '2027-03-31', date '2026-04-01', now(), now())""",
                    fy, who.tenantId(), company);
            for (int i = 1; i <= n; i++) {
                jdbc.update("""
                        insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date,
                            status, taxable_total, grand_total, posted_at, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, date '2026-12-01', 'POSTED', 10, 10, now(), now(), now())""",
                        Uuids.v7(), who.tenantId(), branch, company, fy, "ONB-" + i);
            }
            return null;
        });
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String authorization, String json) throws Exception {
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(request);
    }
}
