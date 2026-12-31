package com.setupsworks.marunthagam.modules.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration.AdminSql;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Set-up help (/api/v1/onboarding/help, AUT-14) on PostgreSQL 17: the call request, the support access consent
 * (grant, revoke, expiry from the database clock, one active, immutability), the append-only support activity, owner-only
 * permissions, cross-tenant isolation, and that no platform route exists that could read data with a grant. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=help-terms"
})
@AutoConfigureMockMvc
class HelpIntegrationTest {

    private static final String URL = "/api/v1/onboarding/help";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AdminSql admin;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    @org.springframework.beans.factory.annotation.Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping handlerMapping;

    @MockitoBean
    EmailSender emailSender;

    // ------------------------------------------------------------------ state and limits

    @Test
    void emptyStateAndLimitsComeFromConfiguration() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "helpempty", "help-terms");
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.callRequest").doesNotExist())
                .andExpect(jsonPath("$.activeGrant").doesNotExist()).andExpect(jsonPath("$.grants.length()").value(0))
                .andExpect(jsonPath("$.events.length()").value(0)).andExpect(jsonPath("$.eventsTotal").value(0))
                .andExpect(jsonPath("$.partner").doesNotExist()).andExpect(jsonPath("$.chat.available").value(false))
                .andExpect(jsonPath("$.serverTime").isNotEmpty())
                .andExpect(jsonPath("$.limits.minHours").value(1)).andExpect(jsonPath("$.limits.defaultHours").value(24))
                .andExpect(jsonPath("$.limits.maxHours").value(168)).andExpect(jsonPath("$.limits.maxAdvanceDays").value(30))
                .andExpect(jsonPath("$.limits.callWindows[0].code").value("MORNING"))
                .andExpect(jsonPath("$.limits.callWindows.length()").value(3))
                .andExpect(jsonPath("$.limits.languages[?(@.code == 'EN')]").isNotEmpty());
        call(get(URL + "/support-events?page=0&size=5"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.totalItems").value(0));
    }

    // ------------------------------------------------------------------ call request

    @Test
    void callRequestValidationOneOpenAndCancel() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "helpcall", "help-terms");
        LocalDate today = LocalDate.now(IST);
        String url = URL + "/call-requests";

        // Bounds: today..today+30 (configuration), a configured window, a mobile number, a short note without control characters.
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(call(today.minusDays(1), "MORNING", "9876543210", "ok")), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_HELP_CALL_DATE_INVALID"));
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(call(today.plusDays(31), "MORNING", "9876543210", "ok")), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_HELP_CALL_DATE_INVALID"));
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(call(today, "MIDNIGHT", "9876543210", "ok")), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_HELP_CALL_WINDOW_INVALID"));
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(call(today, "MORNING", "1234567890", "ok")), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(call(today, "MORNING", "9876543210", "a".repeat(301))), owner)
                .andExpect(status().isBadRequest());
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(call(today, "MORNING", "9876543210", "line\\nbreak")), owner)
                .andExpect(status().isBadRequest());
        call(post(url).contentType(MediaType.APPLICATION_JSON)
                .content("{\"preferredDate\":\"%s\",\"window\":\"MORNING\",\"phone\":\"9876543210\",\"language\":\"ZZ\"}".formatted(today)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_OPTION_INVALID"));
        assertThat(count(owner, "select count(*) from help_call_request")).isZero();

        // The last allowed day works; the phone is stored as +91, the window label comes from configuration.
        String made = call(post(url).contentType(MediaType.APPLICATION_JSON)
                .content(call(today.plusDays(30), "EVENING", "9876543210", "Please call after the shop closes")), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.callRequest.status").value("REQUESTED"))
                .andExpect(jsonPath("$.callRequest.phone").value("+919876543210"))
                .andExpect(jsonPath("$.callRequest.window").value("EVENING"))
                .andExpect(jsonPath("$.callRequest.windowLabel").value("Evening (4 pm to 7 pm)"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.callRequest.id");
        Integer version = JsonPath.read(made, "$.callRequest.version");

        // One open request at a time (service and the partial unique index).
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(call(today, "MORNING", "9876543210", "")), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_HELP_CALL_ALREADY_OPEN"));
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "insert into help_call_request (id, tenant_id, preferred_date, time_window, phone, requested_at, created_at, updated_at) "
                        + "values (?, ?, current_date, 'MORNING', '+919876543210', now(), now(), now())", Uuids.v7(), owner.tenantId())))
                .isInstanceOf(Exception.class);

        // Cancel needs If-Match; a stale one is a conflict; then it works once and the owner can ask again.
        call(post(url + "/" + id + "/cancel"), owner).andExpect(status().isPreconditionRequired());
        call(post(url + "/" + id + "/cancel").header("If-Match", "\"" + (version + 5) + "\""), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(post(url + "/" + id + "/cancel").header("If-Match", "\"" + version + "\""), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.callRequest").doesNotExist());
        call(post(url + "/" + id + "/cancel").header("If-Match", "\"" + (version + 1) + "\""), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_HELP_CALL_NOT_OPEN"));
        call(post(url + "/" + UUID.randomUUID() + "/cancel").header("If-Match", "\"0\""), owner).andExpect(status().isNotFound());
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(call(today, "MORNING", "9876543210", "")), owner)
                .andExpect(status().isCreated());
        assertThat(count(owner, "select count(*) from help_call_request")).isEqualTo(2);

        // Audit: request, cancel, request. The note text itself is never in the audit entry.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'CALL_REQUEST'")).isEqualTo(3);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'CALL_REQUEST' and "
                + "(coalesce(after::text, '') || summary) like '%after the shop closes%'")).isZero();
    }

    // ------------------------------------------------------------------ support access consent

    @Test
    void grantLifecycleOneActiveRevokeIsFinal() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "helpgrant", "help-terms");
        String url = URL + "/support-access";

        // Nothing is chosen for the owner: scope and who it is for are required; hours are bounded by configuration.
        call(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"grantedToKind\":\"SUPPORT\",\"hours\":24}"), owner)
                .andExpect(status().isBadRequest());
        call(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"scope\":\"VIEW\",\"hours\":24}"), owner)
                .andExpect(status().isBadRequest());
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(grant("DELETE_EVERYTHING", "SUPPORT", 24, null)), owner)
                .andExpect(status().isBadRequest());
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(grant("VIEW", "SUPPORT", 0, null)), owner)
                .andExpect(status().isBadRequest());
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(grant("VIEW", "SUPPORT", 169, null)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_SUPPORT_ACCESS_HOURS_INVALID"));
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(grant("VIEW", "SUPPORT", 24, "x".repeat(201))), owner)
                .andExpect(status().isBadRequest());
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(grant("VIEW", "SUPPORT", 24, "tab\\there")), owner)
                .andExpect(status().isBadRequest());
        assertThat(count(owner, "select count(*) from support_access_grant")).isZero();

        // A grant: starts now and ends exactly the chosen hours later by the database clock.
        String made = call(post(url).contentType(MediaType.APPLICATION_JSON).content(grant("VIEW", "SUPPORT", 24, "Help with GST set-up")), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.activeGrant.scope").value("VIEW"))
                .andExpect(jsonPath("$.activeGrant.status").value("ACTIVE")).andExpect(jsonPath("$.activeGrant.active").value(true))
                .andExpect(jsonPath("$.activeGrant.grantedToKind").value("SUPPORT"))
                .andExpect(jsonPath("$.activeGrant.grantedByName").value("Owner helpgrant"))
                .andExpect(jsonPath("$.activeGrant.durationHours").value(24)).andExpect(jsonPath("$.grants.length()").value(1))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.activeGrant.id");
        Integer version = JsonPath.read(made, "$.activeGrant.version");
        Instant grantedAt = Instant.parse(JsonPath.read(made, "$.activeGrant.grantedAt"));
        Instant expiresAt = Instant.parse(JsonPath.read(made, "$.activeGrant.expiresAt"));
        assertThat(java.time.Duration.between(grantedAt, expiresAt)).isEqualTo(java.time.Duration.ofHours(24));
        Integer left = JsonPath.read(made, "$.activeGrant.timeLeftSeconds");
        assertThat(left).isBetween(24 * 3600 - 60, 24 * 3600);

        // Only one active grant: the service says so, and so does the database.
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(grant("ASSIST", "SUPPORT", 1, null)), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_SUPPORT_ACCESS_ALREADY_ACTIVE"));
        assertThatThrownBy(() -> insertGrant(owner, "ACTIVE", "now()", "now() + interval '1 hour'")).isInstanceOf(Exception.class);

        // Revoke: If-Match needed, stale = conflict, then final.
        call(post(url + "/" + id + "/revoke"), owner).andExpect(status().isPreconditionRequired());
        call(post(url + "/" + id + "/revoke").header("If-Match", "\"" + (version + 3) + "\""), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(post(url + "/" + id + "/revoke").header("If-Match", "\"" + version + "\""), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.activeGrant").doesNotExist()).andExpect(jsonPath("$.grants[0].status").value("REVOKED"))
                .andExpect(jsonPath("$.grants[0].active").value(false)).andExpect(jsonPath("$.grants[0].timeLeftSeconds").value(0))
                .andExpect(jsonPath("$.grants[0].revokedByName").value("Owner helpgrant"))
                .andExpect(jsonPath("$.grants[0].revokedAt").isNotEmpty());
        call(post(url + "/" + id + "/revoke").header("If-Match", "\"" + (version + 1) + "\""), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_SUPPORT_ACCESS_NOT_ACTIVE"));
        call(post(url + "/" + UUID.randomUUID() + "/revoke").header("If-Match", "\"0\""), owner).andExpect(status().isNotFound());

        // After a revoke a new grant (the only way to "extend") is allowed; both stay in the history.
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(grant("ASSIST", "SUPPORT", 168, null)), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.activeGrant.scope").value("ASSIST"))
                .andExpect(jsonPath("$.grants.length()").value(2)).andExpect(jsonPath("$.grants[1].status").value("REVOKED"));

        // Audit: grant, revoke, grant; the note text is never in the audit entries.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'SUPPORT_ACCESS_GRANT'")).isEqualTo(3);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'SUPPORT_ACCESS_GRANT' and "
                + "(coalesce(after::text, '') || summary) like '%GST set-up%'")).isZero();
    }

    @Test
    void expiryIsDerivedFromTheDatabaseClockNotAStoredFlag() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "helpexpiry", "help-terms");
        // A grant that is still marked ACTIVE but whose time ran out an hour ago (inserted straight into the table).
        UUID old = insertGrant(owner, "ACTIVE", "now() - interval '3 hours'", "now() - interval '1 hour'");
        call(get(URL), owner).andExpect(jsonPath("$.activeGrant").doesNotExist()).andExpect(jsonPath("$.grants[0].id").value(old.toString()))
                .andExpect(jsonPath("$.grants[0].status").value("EXPIRED")).andExpect(jsonPath("$.grants[0].active").value(false))
                .andExpect(jsonPath("$.grants[0].timeLeftSeconds").value(0));

        // It cannot be revoked (it is over), and a new grant is allowed: the old one is settled as EXPIRED, not left blocking.
        call(post(URL + "/support-access/" + old + "/revoke").header("If-Match", "\"0\""), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_SUPPORT_ACCESS_NOT_ACTIVE"));
        call(post(URL + "/support-access").contentType(MediaType.APPLICATION_JSON).content(grant("VIEW", "SUPPORT", 2, null)), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.activeGrant.id").value(org.hamcrest.Matchers.not(old.toString())))
                .andExpect(jsonPath("$.grants.length()").value(2));
        assertThat(count(owner, "select status from support_access_grant where id = '" + old + "'", String.class)).isEqualTo("EXPIRED");
        assertThat(count(owner, "select count(*) from support_access_grant where status = 'ACTIVE'")).isEqualTo(1);

        // A grant that is about to expire is active until its second passes: expiry in the future is active.
        SignedUp other = CrossTenantSupport.signUp(mvc, "helpsoon", "help-terms");
        UUID soon = insertGrant(other, "ACTIVE", "now() - interval '1 hour'", "now() + interval '1 hour'");
        call(get(URL), other).andExpect(jsonPath("$.activeGrant.id").value(soon.toString()))
                .andExpect(jsonPath("$.activeGrant.timeLeftSeconds").value(org.hamcrest.Matchers.greaterThan(3000)));
    }

    @Test
    void thePartnerCodeFromSignUpCanBeGivenTheSameConsent() throws Exception {
        SignedUp withCode = CrossTenantSupport.signUp(mvc, "helppartner", "help-terms");
        SignedUp without = CrossTenantSupport.signUp(mvc, "helpnopartner", "help-terms");
        // Sign-up stores the code on the tenant (partner_code); there is no partner master, the code string is all there is.
        admin.jdbc().update("update tenant set partner_code = 'PARTNER-7' where id = ?", withCode.tenantId());

        call(get(URL), without).andExpect(jsonPath("$.partner").doesNotExist());
        call(post(URL + "/support-access").contentType(MediaType.APPLICATION_JSON).content(grant("VIEW", "PARTNER", 24, null)), without)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_SUPPORT_ACCESS_NO_PARTNER"));

        call(get(URL), withCode).andExpect(jsonPath("$.partner.code").value("PARTNER-7")).andExpect(jsonPath("$.partner.linked").value(false));
        call(post(URL + "/support-access").contentType(MediaType.APPLICATION_JSON).content(grant("ASSIST", "PARTNER", 12, null)), withCode)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.activeGrant.grantedToKind").value("PARTNER"))
                .andExpect(jsonPath("$.activeGrant.partnerCode").value("PARTNER-7"))
                .andExpect(jsonPath("$.partner.linked").value(true));
        // The database ties a code to the PARTNER kind.
        assertThatThrownBy(() -> insertGrant(without, "EXPIRED", "now() - interval '2 hours'", "now() - interval '1 hour'", "PARTNER", null))
                .as("PARTNER without a code").isInstanceOf(Exception.class);
        assertThatThrownBy(() -> insertGrant(without, "EXPIRED", "now() - interval '2 hours'", "now() - interval '1 hour'", "SUPPORT", "PARTNER-1"))
                .as("a code on a SUPPORT grant").isInstanceOf(Exception.class);
    }

    // ------------------------------------------------------------------ the database holds the rules

    @Test
    void grantsAreImmutableExceptTheEndAndNeverDeleted() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "helpdbgrant", "help-terms");
        UUID grant = insertGrant(a, "ACTIVE", "now()", "now() + interval '24 hours'");

        for (String change : new String[] {"scope = 'ASSIST'", "expires_at = expires_at + interval '10 days'",
                "duration_hours = 100", "granted_to_kind = 'PARTNER', partner_code = 'X1'", "note = 'changed'",
                "granted_by = gen_random_uuid()", "granted_at = granted_at - interval '1 day'",
                "status = 'ACTIVE', version = version + 1"}) {
            assertThatThrownBy(() -> as(a, "update support_access_grant set " + change + " where id = '" + grant + "'"))
                    .as(change).isInstanceOf(Exception.class);
        }
        // Expiring early is refused (it has not expired), and so is revoking without saying when and by whom.
        assertThatThrownBy(() -> as(a, "update support_access_grant set status = 'EXPIRED' where id = '" + grant + "'"))
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> as(a, "update support_access_grant set status = 'REVOKED' where id = '" + grant + "'"))
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> as(a, "delete from support_access_grant where id = '" + grant + "'")).isInstanceOf(Exception.class);
        // Other shapes the CHECKs refuse.
        assertThatThrownBy(() -> insertGrant(a, "REVOKED", "now() - interval '2 hours'", "now() - interval '1 hour'"))
                .as("REVOKED without revoked_at/by").isInstanceOf(Exception.class);
        assertThatThrownBy(() -> as(a, "insert into support_access_grant (id, tenant_id, scope, granted_to_kind, status, granted_at, granted_by,"
                + " duration_hours, expires_at, created_at, updated_at) values (gen_random_uuid(), '" + a.tenantId()
                + "', 'VIEW', 'SUPPORT', 'EXPIRED', now() - interval '2 hours', '" + a.userId()
                + "', 0, now() - interval '1 hour', now(), now())")).as("zero hours").isInstanceOf(Exception.class);
        assertThatThrownBy(() -> as(a, "insert into support_access_grant (id, tenant_id, scope, granted_to_kind, status, granted_at, granted_by,"
                + " duration_hours, expires_at, created_at, updated_at) values (gen_random_uuid(), '" + a.tenantId()
                + "', 'VIEW', 'SUPPORT', 'EXPIRED', now(), '" + a.userId() + "', 1, now() - interval '1 hour', now(), now())"))
                .as("expires before granted").isInstanceOf(Exception.class);
        assertThatThrownBy(() -> as(a, "insert into support_access_grant (id, tenant_id, scope, granted_to_kind, status, granted_at, granted_by,"
                + " duration_hours, expires_at, created_at, updated_at) values (gen_random_uuid(), '" + a.tenantId()
                + "', 'EDIT', 'SUPPORT', 'EXPIRED', now() - interval '2 hours', '" + a.userId()
                + "', 1, now() - interval '1 hour', now(), now())")).as("unknown scope").isInstanceOf(Exception.class);

        // The one allowed change: end it now. Afterwards nothing changes any more.
        as(a, "update support_access_grant set status = 'REVOKED', revoked_at = now(), revoked_by = '" + a.userId()
                + "', version = version + 1 where id = '" + grant + "'");
        assertThatThrownBy(() -> as(a, "update support_access_grant set note = 'later' where id = '" + grant + "'")).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> as(a, "update support_access_grant set status = 'ACTIVE', revoked_at = null, revoked_by = null where id = '"
                + grant + "'")).isInstanceOf(Exception.class);
    }

    @Test
    void supportActivityIsAppendOnlyTenantReadableAndNotWritableByTheBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "helpevta", "help-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "helpevtb", "help-terms");
        UUID grantA = insertGrant(a, "ACTIVE", "now()", "now() + interval '24 hours'");
        UUID grantB = insertGrant(b, "ACTIVE", "now()", "now() + interval '24 hours'");

        // What the FUTURE staff tooling will do: write through the system context (never a signed-in business user).
        UUID first = insertEvent(a, grantA, "Asha (Marunthagam support)", "VIEWED_ITEMS", "ITEM", "item-1", "Looked at the medicine list");
        insertEvent(a, grantA, "Asha (Marunthagam support)", "VIEWED_ITEMS", "ITEM", "item-2", "Looked at one medicine");
        insertEvent(b, grantB, "Ravi (Marunthagam support)", "VIEWED_ITEMS", null, null, "Looked at tenant B's list");

        // The owner reads their own, newest first, paged; another business sees only its own.
        call(get(URL), a).andExpect(jsonPath("$.eventsTotal").value(2)).andExpect(jsonPath("$.events.length()").value(2))
                .andExpect(jsonPath("$.events[0].actorName").value("Asha (Marunthagam support)"))
                .andExpect(jsonPath("$.events[0].summary").value("Looked at one medicine"));
        call(get(URL + "/support-events?page=1&size=1"), a).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(first.toString())).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));
        call(get(URL), b).andExpect(jsonPath("$.eventsTotal").value(1)).andExpect(jsonPath("$.events[0].summary").value("Looked at tenant B's list"));
        assertThat(count(a, "select count(*) from support_access_event")).isEqualTo(2);

        // A signed-in business cannot write one (RLS); no one can change, delete or truncate one (policies and triggers).
        assertThatThrownBy(() -> as(a, "insert into support_access_event (id, tenant_id, grant_id, actor_name, action, summary) values "
                + "(gen_random_uuid(), '" + a.tenantId() + "', '" + grantA + "', 'Me', 'FAKE_ACTION', 'forged')")).isInstanceOf(Exception.class);
        // The app's own database user has no update / delete policy at all, so such a statement touches no row.
        assertThat(TenantContext.callAsSystem(() -> jdbc.update("update support_access_event set summary = 'edited' where id = ?", first))).isZero();
        assertThat(TenantContext.callAsSystem(() -> jdbc.update("delete from support_access_event where id = ?", first))).isZero();
        assertThat(admin.jdbc().queryForObject("select summary from support_access_event where id = ?", String.class, first))
                .isEqualTo("Looked at the medicine list");
        // The owner of the table (superuser) is stopped by the triggers.
        assertThatThrownBy(() -> admin.jdbc().update("update support_access_event set summary = 'edited' where id = ?", first)).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> admin.jdbc().update("delete from support_access_event where id = ?", first)).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> admin.jdbc().execute("truncate support_access_event")).isInstanceOf(Exception.class);
        // An event must name a grant of its own tenant.
        assertThatThrownBy(() -> insertEvent(a, grantB, "Asha", "VIEWED_ITEMS", null, null, "wrong tenant's grant")).isInstanceOf(Exception.class);
        assertThat(count(a, "select count(*) from support_access_event")).isEqualTo(2);
    }

    // ------------------------------------------------------------------ permissions, tenants, no data access

    @Test
    void ownerOnlyAndAnotherBusinessSeesNothing() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "helppera", "help-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "helpperb", "help-terms");
        LocalDate today = LocalDate.now(IST);
        String made = call(post(URL + "/call-requests").contentType(MediaType.APPLICATION_JSON)
                .content(call(today, "MORNING", "9876543210", "")), a).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String callId = JsonPath.read(made, "$.callRequest.id");
        String granted = call(post(URL + "/support-access").contentType(MediaType.APPLICATION_JSON).content(grant("VIEW", "SUPPORT", 24, null)), a)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String grantId = JsonPath.read(granted, "$.activeGrant.id");

        // Another business: its own empty state; the first one's call and grant are 404 (never 403, never visible).
        call(get(URL), b).andExpect(jsonPath("$.callRequest").doesNotExist()).andExpect(jsonPath("$.activeGrant").doesNotExist())
                .andExpect(jsonPath("$.grants.length()").value(0));
        call(post(URL + "/call-requests/" + callId + "/cancel").header("If-Match", "\"0\""), b).andExpect(status().isNotFound());
        call(post(URL + "/support-access/" + grantId + "/revoke").header("If-Match", "\"0\""), b).andExpect(status().isNotFound());
        assertThat(count(b, "select count(*) from support_access_grant")).isZero();
        call(get(URL), a).andExpect(jsonPath("$.activeGrant.id").value(grantId)).andExpect(jsonPath("$.callRequest.id").value(callId));

        // Only the owner: other roles are denied the read and every change. No token = 401.
        for (String role : new String[] {"BRANCH_MANAGER", "ADMIN", "PHARMACIST", "BILLING_OPERATOR", "ACCOUNTANT"}) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(URL + "/support-events").header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(post(URL + "/support-access").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                    .content(grant("VIEW", "SUPPORT", 1, null))).andExpect(status().isForbidden());
            mvc.perform(post(URL + "/support-access/" + grantId + "/revoke").header("Authorization", bearer).header("If-Match", "\"0\""))
                    .andExpect(status().isForbidden());
            mvc.perform(post(URL + "/call-requests").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                    .content(call(today, "MORNING", "9876543210", ""))).andExpect(status().isForbidden());
        }
        assertThat(count(a, "select count(*) from support_access_grant where status = 'ACTIVE'")).isEqualTo(1);
        call(get(URL), null).andExpect(status().isUnauthorized());
        call(post(URL + "/support-access").contentType(MediaType.APPLICATION_JSON).content(grant("VIEW", "SUPPORT", 1, null)), null)
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aGrantOpensNoWayToReadData() {
        // The grant is a consent record: the only platform (Marunthagam staff) routes that mention support are the two that
        // check it (PLT-15: whether the owner allowed it, and opening a read-only session) and the ticket desk (ADM-17),
        // which shows only what a business wrote to Marunthagam. The only help routes are the owner's own, under
        // /api/v1/onboarding/help, and the help centre's articles. The one staff route with "help" in it assigns a set-up
        // helper to a business (PLT-28) and reads none of its data.
        List<String> platform = handlerMapping.getHandlerMethods().keySet().stream().map(RequestMappingInfo::toString)
                .filter(s -> s.contains("/api/v1/platform")).toList();
        assertThat(platform.stream().filter(s -> s.contains("help") || s.contains("impersonat")).map(HelpIntegrationTest::route))
                .containsExactly("PUT /api/v1/platform/onboarding/businesses/{id}/helper");
        assertThat(platform.stream().filter(s -> s.contains("support")).map(HelpIntegrationTest::route))
                .containsExactlyInAnyOrder("GET /api/v1/platform/customers/{id}/support-access",
                        "POST /api/v1/platform/customers/{id}/support-session",
                        "GET /api/v1/platform/support/tickets", "GET /api/v1/platform/support/tickets/{id}",
                        "POST /api/v1/platform/support/tickets/{id}/messages");
        List<String> helpRoutes = handlerMapping.getHandlerMethods().keySet().stream().map(RequestMappingInfo::toString)
                .filter(s -> !s.contains("/api/v1/platform"))
                .filter(s -> s.contains("support-access") || s.contains("support-events") || s.contains("/help")).toList();
        assertThat(helpRoutes).isNotEmpty().allMatch(s -> s.contains("/api/v1/onboarding/help") || route(s).equals("GET /api/v1/support/help"));
    }

    /** "{GET [/path], produces [...]}" as "GET /path". */
    private static String route(String mapping) {
        return mapping.replaceFirst("^\\{(\\w+) \\[([^\\]]+)].*$", "$1 $2");
    }

    // ------------------------------------------------------------------ helpers

    private static String call(LocalDate date, String window, String phone, String note) {
        return "{\"preferredDate\":\"%s\",\"window\":\"%s\",\"phone\":\"%s\",\"note\":\"%s\"}".formatted(date, window, phone, note);
    }

    private static String grant(String scope, String kind, int hours, String note) {
        return "{\"scope\":\"%s\",\"grantedToKind\":\"%s\",\"hours\":%d%s}".formatted(scope, kind, hours,
                note == null ? "" : ",\"note\":\"" + note + "\"");
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(who == null ? req : req.header("Authorization", who.bearer()));
    }

    private void as(SignedUp who, String sql) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql));
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private <T> T count(SignedUp who, String sql, Class<T> type) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, type));
    }

    /** Inserts a grant row directly (start and end as SQL expressions) as the business's own database user. */
    private UUID insertGrant(SignedUp who, String status, String grantedAt, String expiresAt, String kind, String partnerCode) {
        UUID id = Uuids.v7();
        String code = partnerCode == null ? "null" : "'" + partnerCode + "'";
        as(who, "insert into support_access_grant (id, tenant_id, scope, granted_to_kind, partner_code, status, granted_at, "
                + "granted_by, duration_hours, expires_at, created_at, updated_at) values ('" + id + "', '" + who.tenantId()
                + "', 'VIEW', '" + kind + "', " + code + ", '" + status + "', " + grantedAt + ", '" + who.userId() + "', 1, "
                + expiresAt + ", now(), now())");
        return id;
    }

    private UUID insertGrant(SignedUp who, String status, String grantedAt, String expiresAt) {
        return insertGrant(who, status, grantedAt, expiresAt, "SUPPORT", null);
    }

    private UUID insertEvent(SignedUp who, UUID grantId, String actor, String action, String entityType, String entityId, String summary) {
        UUID id = Uuids.v7();
        TenantContext.runAsSystem(() -> jdbc.update("insert into support_access_event (id, tenant_id, grant_id, actor_name, action, entity_type, "
                + "entity_id, summary) values (?, ?, ?, ?, ?, ?, ?, ?)", id, who.tenantId(), grantId, actor, action, entityType, entityId, summary));
        return id;
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
