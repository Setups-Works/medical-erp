package com.setupsworks.marunthagam.modules.party;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Party self-registration links (/masters/parties/invite, PTY-33) on PostgreSQL 17: staff make a link (shown once, only its hash
 * kept, emailed when asked), the party opens and submits with no account (once), staff approve (the customer is made through
 * Add customer) or reject with a reason, a link can be revoked or expires, every reason a link fails is the same 404, other
 * businesses see nothing and the permissions hold. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class PartyRegistrationIntegrationTest {

    private static final String BASE = "/api/v1/party-registrations";
    private static final String PUBLIC = "/api/v1/public/party-registration/";
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;

    private static String form(String name, String kind) {
        return """
                {"name":"%s","kind":"%s","registrationType":"UNREGISTERED","gstin":null,
                 "contacts":[{"type":"PRIMARY","person":"Primary Person","email":"owner@example.test","mobile":"9876543210"}],
                 "addresses":[{"type":"BILLING","line1":"1 Example Street","pincode":"600001","stateCode":"33","city":"Example City"}],
                 "licences":[{"kind":"DRUG","form":"20B","number":"DL-SYN-009","validTo":"2030-12-31"}]}"""
                .formatted(name, kind);
    }

    private String makeLink(SignedUp who, String body) throws Exception {
        return mvc.perform(post(BASE).header("Authorization", who.bearer()).contentType(JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    }

    private static String token(String created) {
        String link = JsonPath.read(created, "$.link");
        return link.substring(link.indexOf("token=") + 6);
    }

    private ResultActions get1(String bearer, String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", bearer));
    }

    private long count(SignedUp who, String sql) {
        Number n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Number.class));
        return n == null ? 0 : n.longValue();
    }

    @Test
    void aLinkIsMadeOnceFilledByThePartyAndApprovedIntoACustomer() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "preg1", "items-terms");
        when(emailSender.enabled()).thenReturn(true);
        String created = makeLink(owner, "{\"recipientName\":\"Ravi Medicals\",\"recipientEmail\":\"ravi@example.test\",\"note\":\"Wholesale account\"}");
        String id = JsonPath.read(created, "$.registration.id");
        String token = token(created);
        assertThat((Boolean) JsonPath.read(created, "$.emailed")).isTrue();
        ArgumentCaptor<EmailSender.OutgoingEmail> mail = ArgumentCaptor.forClass(EmailSender.OutgoingEmail.class);
        verify(emailSender, org.mockito.Mockito.atLeastOnce()).send(mail.capture());
        var linkMail = mail.getAllValues().stream().filter(m -> "ravi@example.test".equals(m.to())).toList();
        assertThat(linkMail).hasSize(1);
        assertThat(linkMail.get(0).text()).contains(token);
        // Only the hash is kept.
        assertThat(count(owner, "select count(*) from party_registration where token_hash <> '" + token + "' and length(token_hash) = 64")).isEqualTo(1);
        assertThat(count(owner, "select count(*) from party_registration where token_hash = '" + token + "'")).isZero();

        // The party opens the form with no sign-in.
        mvc.perform(get(PUBLIC + token)).andExpect(status().isOk()).andExpect(jsonPath("$.recipientName").value("Ravi Medicals"))
                .andExpect(jsonPath("$.options.customerTypes.length()").value(org.hamcrest.Matchers.greaterThan(0)))
                .andExpect(jsonPath("$.options.states.length()").value(org.hamcrest.Matchers.greaterThan(0)));
        // Bad input is refused by the same rules as Add customer; nothing is kept.
        mvc.perform(post(PUBLIC + token).contentType(JSON).content(form("", "RETAILER"))).andExpect(status().isBadRequest());
        mvc.perform(post(PUBLIC + token).contentType(JSON).content(form("Ravi Medicals", "NOT_A_TYPE"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_REGISTRATION_INVALID"));
        assertThat(count(owner, "select count(*) from party_registration where payload is not null")).isZero();
        // It submits once.
        mvc.perform(post(PUBLIC + token).contentType(JSON).content(form("Ravi Medicals Pvt", "RETAILER"))).andExpect(status().isNoContent());
        mvc.perform(post(PUBLIC + token).contentType(JSON).content(form("Second try", "RETAILER"))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PARTY_REGISTRATION_LINK_INVALID"));
        mvc.perform(get(PUBLIC + token)).andExpect(status().isNotFound());

        // Staff see it waiting; no customer exists yet.
        get1(owner.bearer(), BASE).andExpect(jsonPath("$.counts.PENDING").value(1)).andExpect(jsonPath("$.items[0].status").value("PENDING"))
                .andExpect(jsonPath("$.items[0].submittedName").value("Ravi Medicals Pvt"));
        assertThat(count(owner, "select count(*) from party where name = 'Ravi Medicals Pvt'")).isZero();
        String detail = get1(owner.bearer(), BASE + "/" + id).andExpect(jsonPath("$.submitted.name").value("Ravi Medicals Pvt"))
                .andExpect(jsonPath("$.submitted.licences[0].number").value("DL-SYN-009")).andReturn().getResponse().getContentAsString();
        int version = ((Number) JsonPath.read(detail, "$.version")).intValue();

        // Approving creates the customer through Add customer.
        mvc.perform(post(BASE + "/" + id + "/approve").header("Authorization", owner.bearer()).header("If-Match", "\"" + (version + 9) + "\""))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        mvc.perform(post(BASE + "/" + id + "/approve").header("Authorization", owner.bearer()).header("If-Match", "\"" + version + "\""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED")).andExpect(jsonPath("$.partyId").isNotEmpty());
        assertThat(count(owner, "select count(*) from party where name = 'Ravi Medicals Pvt' and is_active")).isEqualTo(1);
        assertThat(count(owner, "select count(*) from party_licence l join party p on p.id = l.party_id where p.name = 'Ravi Medicals Pvt'")).isEqualTo(1);
        mvc.perform(post(BASE + "/" + id + "/approve").header("Authorization", owner.bearer()).header("If-Match", "\"" + (version + 1) + "\""))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PARTY_REGISTRATION_NOT_PENDING"));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'PARTY_REGISTRATION'")).isGreaterThanOrEqualTo(3);
    }

    @Test
    void rejectingNeedsAReasonAndALinkCanBeRevokedOrExpire() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "preg2", "items-terms");
        // A fixed type on the link overrides what the party sends.
        String created = makeLink(owner, "{\"recipientName\":\"Asha Stores\",\"kind\":\"RETAILER\"}");
        assertThat((Boolean) JsonPath.read(created, "$.emailed")).isFalse();
        String id = JsonPath.read(created, "$.registration.id");
        mvc.perform(post(PUBLIC + token(created)).contentType(JSON).content(form("Asha Stores", "WALK_IN"))).andExpect(status().isNoContent());
        assertThat(count(owner, "select count(*) from party_registration where payload ->> 'kind' = 'RETAILER'")).isEqualTo(1);
        mvc.perform(post(BASE + "/" + id + "/reject").header("Authorization", owner.bearer()).header("If-Match", "\"1\"").contentType(JSON)
                .content("{\"reason\":\"no\"}")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PARTY_REGISTRATION_INVALID"));
        mvc.perform(post(BASE + "/" + id + "/reject").header("Authorization", owner.bearer()).header("If-Match", "\"1\"").contentType(JSON)
                .content("{\"reason\":\"Licence number doesn't match\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectReason").value("Licence number doesn't match"));
        assertThat(count(owner, "select count(*) from party where name = 'Asha Stores'")).isZero();

        // Revoke an unused link: the party's page then fails like any other bad link.
        String second = makeLink(owner, "{\"recipientName\":\"Old Link\"}");
        String id2 = JsonPath.read(second, "$.registration.id");
        mvc.perform(post(BASE + "/" + id2 + "/revoke").header("Authorization", owner.bearer()).header("If-Match", "\"0\"")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVOKED"));
        mvc.perform(get(PUBLIC + token(second))).andExpect(status().isNotFound());
        mvc.perform(post(BASE + "/" + id2 + "/revoke").header("Authorization", owner.bearer()).header("If-Match", "\"1\"")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PARTY_REGISTRATION_NOT_OPEN"));

        // An expired link fails the same way and lists as EXPIRED.
        String third = makeLink(owner, "{\"recipientName\":\"Late Link\"}");
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update party_registration set expires_at = now() - interval '1 day' where recipient_name = 'Late Link'"));
        mvc.perform(get(PUBLIC + token(third))).andExpect(status().isNotFound());
        get1(owner.bearer(), BASE + "?status=EXPIRED").andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].recipientName").value("Late Link"));
        get1(owner.bearer(), BASE + "?status=SENT").andExpect(jsonPath("$.totalItems").value(0));
        get1(owner.bearer(), BASE + "?status=NOPE").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PARTY_REGISTRATION_STATUS_INVALID"));
        get1(owner.bearer(), BASE + "?q=asha").andExpect(jsonPath("$.totalItems").value(1));
        // Guesses learn nothing.
        mvc.perform(get(PUBLIC + "x")).andExpect(status().isNotFound());
        mvc.perform(get(PUBLIC + "A".repeat(43))).andExpect(status().isNotFound());
    }

    @Test
    void anApprovalTheAddCustomerRulesRefuseKeepsTheSubmissionPending() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "preg3", "items-terms");
        String created = makeLink(owner, "{\"recipientName\":\"Bad Gstin\"}");
        String id = JsonPath.read(created, "$.registration.id");
        mvc.perform(post(PUBLIC + token(created)).contentType(JSON).content(form("Bad Gstin Co", "RETAILER").replace("\"gstin\":null", "\"gstin\":\"27AAAAA0000A1Z5\"")
                .replace("UNREGISTERED", "REGULAR"))).andExpect(status().isNoContent());
        mvc.perform(post(BASE + "/" + id + "/approve").header("Authorization", owner.bearer()).header("If-Match", "\"1\"")).andExpect(status().is4xxClientError());
        get1(owner.bearer(), BASE + "/" + id).andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.partyId").isEmpty());
        assertThat(count(owner, "select count(*) from party where name = 'Bad Gstin Co'")).isZero();
    }

    @Test
    void anotherBusinessAndTheWrongRolesSeeNothing() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "preg4", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "preg5", "items-terms");
        String created = makeLink(owner, "{\"recipientName\":\"Mine Only\"}");
        String id = JsonPath.read(created, "$.registration.id");
        get1(other.bearer(), BASE + "/" + id).andExpect(status().isNotFound());
        get1(other.bearer(), BASE).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(post(BASE + "/" + id + "/revoke").header("Authorization", other.bearer()).header("If-Match", "\"0\"")).andExpect(status().isNotFound());
        mvc.perform(post(BASE + "/" + id + "/approve").header("Authorization", other.bearer()).header("If-Match", "\"0\"")).andExpect(status().isNotFound());
        // The link opens the form of the business that made it, whoever is signed in.
        mvc.perform(get(PUBLIC + token(created)).header("Authorization", other.bearer())).andExpect(status().isOk());
        // Validation of the link itself.
        mvc.perform(post(BASE).header("Authorization", owner.bearer()).contentType(JSON).content("{\"recipientName\":\"\"}")).andExpect(status().isBadRequest());
        mvc.perform(post(BASE).header("Authorization", owner.bearer()).contentType(JSON).content("{\"recipientName\":\"X\",\"recipientEmail\":\"bad\"}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_REGISTRATION_EMAIL_INVALID"));
        mvc.perform(post(BASE).header("Authorization", owner.bearer()).contentType(JSON).content("{\"recipientName\":\"X\",\"kind\":\"NOPE\"}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_REGISTRATION_KIND_INVALID"));
        // A billing operator can't see or make links; unauthenticated calls to the staff side fail.
        String operator = staff(owner, "BILLING_OPERATOR");
        get1(operator, BASE).andExpect(status().isForbidden());
        mvc.perform(post(BASE).header("Authorization", operator).contentType(JSON).content("{\"recipientName\":\"X\"}")).andExpect(status().isForbidden());
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        // The branch manager may.
        String manager = staff(owner, "BRANCH_MANAGER");
        get1(manager, BASE).andExpect(status().isOk());
        get1(manager, BASE + "/options").andExpect(jsonPath("$.canManage").value(true));
        // Nothing in the tables can be reached across businesses.
        assertThat(count(other, "select count(*) from party_registration")).isZero();
    }

    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
