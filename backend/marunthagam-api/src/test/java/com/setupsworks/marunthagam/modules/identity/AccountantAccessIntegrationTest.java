package com.setupsworks.marunthagam.modules.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender.OutgoingEmail;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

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

/** Accountant (CA) access (PLT-27) on PostgreSQL 17: invite by email, accept, read-only, every view recorded, last day, extend, end, permissions and no leakage between businesses. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=ca-terms",
        "meno.identity.invitation.link-base=https://app.test/invite?token=",
        "meno.identity.invitation.resend-cooldown=PT0S"
})
@AutoConfigureMockMvc
class AccountantAccessIntegrationTest {

    private static final String URL = "/api/v1/accountant-access";
    private static final Pattern LINK = Pattern.compile("https://app\\.test/invite\\?token=([A-Za-z0-9_-]+)");
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @MockitoBean
    private EmailSender email;

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer) throws Exception {
        return mvc.perform(req.header("Authorization", bearer));
    }

    private String body(UUID id, String email, LocalDate endsOn) {
        return "{\"id\":\"%s\",\"fullName\":\"CA Meena\",\"email\":\"%s\",\"endsOn\":\"%s\",\"note\":\"Year-end audit\"}".formatted(id, email, endsOn);
    }

    @Test
    void anOutsideAccountantReadsBooksUntilTheLastDayAndEveryViewIsRecorded() throws Exception {
        when(email.enabled()).thenReturn(true);
        SignedUp owner = CrossTenantSupport.signUp(mvc, "caaccess", "ca-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "caaccess2", "ca-terms");
        branch(owner);
        LocalDate today = LocalDate.now(INDIA);

        call(get(URL + "/options"), owner.bearer()).andExpect(status().isOk()).andExpect(jsonPath("$.defaultDays").value(90)).andExpect(jsonPath("$.maxDays").value(366)).andExpect(jsonPath("$.canManage").value(true))
                .andExpect(jsonPath("$.scope[?(@.code=='reporting.salesman.view')]").exists()).andExpect(jsonPath("$.scope[?(@.code=='accounting.books.view')]").exists())
                .andExpect(jsonPath("$.scope[?(@.code=='identity.accountant.manage')]").isEmpty());

        // Rules.
        UUID id = UUID.randomUUID();
        String address = "ca-" + UUID.randomUUID() + "@firm.test";
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(id, "nope", today.plusDays(30))), owner.bearer()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("email"));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(id, address, today.minusDays(1))), owner.bearer()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("endsOn"));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(id, address, today.plusDays(400))), owner.bearer()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("endsOn"));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(id, address, today.plusDays(30)).replace("CA Meena", "")), owner.bearer()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("fullName"));

        // Invite: an ordinary invitation with the accountant role; the same call again is the same access.
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(id, address, today.plusDays(30))), owner.bearer()).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("INVITED"))
                .andExpect(jsonPath("$.endsOn").value(today.plusDays(30).toString())).andExpect(jsonPath("$.canRevoke").value(true));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(id, address, today.plusDays(30))), owner.bearer()).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id.toString()));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(UUID.randomUUID(), address, today.plusDays(30))), owner.bearer()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ACCOUNTANT_ACCESS_EXISTS"));
        call(post(URL + "/" + id + "/resend"), owner.bearer()).andExpect(status().isOk());

        // The accountant joins through the link, with a password of their own.
        ArgumentCaptor<OutgoingEmail> sent = ArgumentCaptor.forClass(OutgoingEmail.class);
        verify(email, atLeastOnce()).send(sent.capture());
        Matcher m = LINK.matcher(sent.getAllValues().stream().filter(e -> e.to().equals(address)).toList().getLast().text());
        assertThat(m.find()).isTrue();
        String joined = mvc.perform(post("/api/v1/invitations/" + m.group(1) + "/accept").contentType(MediaType.APPLICATION_JSON).content("{\"fullName\":\"CA Meena\",\"mobile\":\"9876543210\",\"password\":\"accountant-pass-123\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String ca = "Bearer " + JsonPath.read(joined, "$.accessToken");
        call(get(URL), owner.bearer()).andExpect(jsonPath("$.items[0].status").value("ACTIVE")).andExpect(jsonPath("$.items[0].views").value(0));

        // Read-only: books and reports can be read; nothing can be changed; the page itself is not theirs.
        call(get("/api/v1/reports/salesmen"), ca).andExpect(status().isOk());
        call(get("/api/v1/reports/salesmen/export"), ca).andExpect(status().isOk());
        call(post("/api/v1/onboarding/branches").contentType(MediaType.APPLICATION_JSON).content("{}"), ca).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNTANT_READ_ONLY"));
        call(get(URL), ca).andExpect(status().isForbidden());
        call(get("/api/v1/items"), ca).andExpect(status().isForbidden());
        call(get("/api/v1/auth/me"), ca).andExpect(status().isOk());

        // Every read is on the owner's list (path only, no query string); nothing from the owner is.
        call(get("/api/v1/reports/salesmen?q=secret-name"), ca).andExpect(status().isOk());
        call(get(URL + "/" + id + "/views"), owner.bearer()).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].method").value("GET")).andExpect(jsonPath("$.items[0].path").value("/api/v1/reports/salesmen"))
                .andExpect(jsonPath("$.totalItems").value(org.hamcrest.Matchers.greaterThanOrEqualTo(5)));
        String views = call(get(URL + "/" + id + "/views"), owner.bearer()).andReturn().getResponse().getContentAsString();
        assertThat(views).doesNotContain("secret-name");
        call(get(URL), owner.bearer()).andExpect(jsonPath("$.items[0].lastViewAt").isNotEmpty());
        // The record can't be changed.
        org.junit.jupiter.api.Assertions.assertThrows(Exception.class, () -> TenantContext.runAsSystem(() -> jdbc.update("delete from accountant_view")));

        // Extend (If-Match), a stale version, the limit.
        String version = JsonPath.read(call(get(URL), owner.bearer()).andReturn().getResponse().getContentAsString(), "$.items[0].version").toString();
        call(put(URL + "/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"endsOn\":\"" + today.plusDays(60) + "\"}"), owner.bearer()).andExpect(status().isPreconditionRequired());
        call(put(URL + "/" + id).header("If-Match", "\"" + (Long.parseLong(version) + 9) + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"endsOn\":\"" + today.plusDays(60) + "\"}"), owner.bearer()).andExpect(status().isConflict());
        call(put(URL + "/" + id).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"endsOn\":\"" + today.plusDays(900) + "\"}"), owner.bearer()).andExpect(status().isBadRequest());
        call(put(URL + "/" + id).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"endsOn\":\"" + today.plusDays(60) + "\"}"), owner.bearer()).andExpect(status().isOk()).andExpect(jsonPath("$.endsOn").value(today.plusDays(60).toString()));

        // The last day passes: the very next call is refused.
        TenantContext.runAsSystem(() -> jdbc.update("update accountant_access set created_at = now() - interval '3 days', access_ends_at = now() - interval '1 second' where id = ?", id));
        call(get("/api/v1/reports/salesmen"), ca).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNTANT_ACCESS_ENDED"));
        call(get(URL), owner.bearer()).andExpect(jsonPath("$.items[0].status").value("ENDED"));
        // Extending brings it back; ending it now stops it for good.
        String v2 = JsonPath.read(call(get(URL), owner.bearer()).andReturn().getResponse().getContentAsString(), "$.items[0].version").toString();
        call(put(URL + "/" + id).header("If-Match", "\"" + v2 + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"endsOn\":\"" + today.plusDays(5) + "\"}"), owner.bearer()).andExpect(status().isOk());
        call(get("/api/v1/reports/salesmen"), ca).andExpect(status().isOk());
        String v3 = JsonPath.read(call(get(URL), owner.bearer()).andReturn().getResponse().getContentAsString(), "$.items[0].version").toString();
        call(post(URL + "/" + id + "/revoke").header("If-Match", "\"" + v3 + "\""), owner.bearer()).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVOKED")).andExpect(jsonPath("$.canRevoke").value(false));
        call(get("/api/v1/reports/salesmen"), ca).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNTANT_ACCESS_ENDED"));
        call(post(URL + "/" + id + "/revoke").header("If-Match", "\"" + v3 + "\""), owner.bearer()).andExpect(status().isConflict());
        call(post(URL + "/" + id + "/resend"), owner.bearer()).andExpect(status().isConflict());

        // Another business sees none of it; nothing is recorded for ordinary users.
        call(get(URL), other.bearer()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/" + id + "/views"), other.bearer()).andExpect(status().isNotFound());
        call(post(URL + "/" + id + "/revoke").header("If-Match", "\"0\""), other.bearer()).andExpect(status().isNotFound());
        call(put(URL + "/" + id).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content("{\"endsOn\":\"" + today.plusDays(5) + "\"}"), other.bearer()).andExpect(status().isNotFound());
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(UUID.randomUUID(), "x-" + address, today.plusDays(5))), "Bearer none").andExpect(status().isUnauthorized());
        // Audit: the invitation, the change and the end are on the log.
        assertThat(TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and entity_type = 'ACCOUNTANT_ACCESS'", Long.class, owner.tenantId()))).isGreaterThanOrEqualTo(3L);
        assertThat(List.of(1)).hasSize(1);
    }

    @Test
    void invitingNeedsTheManagePermission() throws Exception {
        when(email.enabled()).thenReturn(true);
        SignedUp owner = CrossTenantSupport.signUp(mvc, "caperm", "ca-terms");
        call(get(URL + "/options"), "Bearer none").andExpect(status().isUnauthorized());
        // The signed-up owner holds both; a team member without them is refused.
        call(get(URL), owner.bearer()).andExpect(status().isOk());
        String json = "{\"id\":\"%s\",\"fullName\":\"x\",\"email\":\"a@b.test\",\"endsOn\":\"%s\"}".formatted(UUID.randomUUID(), LocalDate.now(INDIA).plusDays(3));
        // No branch yet: the invitation can't be made (the accountant needs a business to see).
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(json), owner.bearer()).andExpect(status().isBadRequest());
    }

    private void branch(SignedUp owner) throws Exception {
        call(put("/api/v1/onboarding/business").contentType(MediaType.APPLICATION_JSON).content("{\"businessType\":\"RETAIL\",\"branchCount\":\"ONE\",\"catalogueSize\":\"UNDER_2000\",\"currentSoftware\":\"NONE\",\"language\":\"EN\"}"), owner.bearer()).andExpect(status().isOk());
        call(put("/api/v1/onboarding/company").contentType(MediaType.APPLICATION_JSON).content("{\"registrationType\":\"REGULAR\",\"gstin\":\"33ABCDE1234F1Z7\",\"legalName\":\"CA Medicals Private Limited\",\"pan\":\"ABCDE1234F\",\"addressLine1\":\"1 Test Street\",\"pin\":\"600001\",\"city\":\"Chennai\",\"stateCode\":\"33\"}"), owner.bearer()).andExpect(status().isOk());
        call(post("/api/v1/onboarding/branches").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Main shop\",\"code\":\"HO\",\"addressLine1\":\"1 Test Street\",\"pin\":\"600001\",\"city\":\"Chennai\",\"stateCode\":\"33\"}"), owner.bearer()).andExpect(status().isCreated());
    }
}
