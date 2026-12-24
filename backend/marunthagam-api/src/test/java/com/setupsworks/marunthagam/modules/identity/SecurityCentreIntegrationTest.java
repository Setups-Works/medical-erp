package com.setupsworks.marunthagam.modules.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.crypto.SoftwareKey;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Security centre (SEC-12) and login protection (SEC-13) on PostgreSQL 17: passkeys, the score, new-device and new-network alerts, the passkey step-up, sessions, policy, permissions and no leakage between businesses. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=sc-terms",
        "meno.identity.webauthn.rp-id=app.meno.test",
        "meno.identity.webauthn.origins=https://app.meno.test"
})
@AutoConfigureMockMvc
class SecurityCentreIntegrationTest {

    private static final String SC = "/api/v1/security-centre";
    private static final String PK = "/api/v1/security/passkeys";
    private static final String PASS = "tenant-pass-123";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AppUserRepository users;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer) throws Exception {
        return mvc.perform(req.header("Authorization", bearer));
    }

    private ResultActions login(String email, String device, String ip) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).header("User-Agent", device).with(r -> {
            r.setRemoteAddr(ip);
            return r;
        }).content("{\"identifier\":\"%s\",\"password\":\"%s\"}".formatted(email, PASS)));
    }

    private String register(String bearer, SoftwareKey key, String label) throws Exception {
        String opt = call(post(PK + "/options"), bearer).andExpect(status().isOk()).andExpect(jsonPath("$.publicKey.rp.id").value("app.meno.test")).andReturn().getResponse().getContentAsString();
        SoftwareKey.Created made = key.create(JsonPath.read(opt, "$.publicKey.challenge"));
        return "{\"challengeId\":\"%s\",\"label\":\"%s\",\"clientDataJSON\":\"%s\",\"attestationObject\":\"%s\"}".formatted(JsonPath.read(opt, "$.challengeId"), label, made.clientDataJSON(), made.attestationObject());
    }

    @Test
    void passkeysScoreAlertsAndTheStepUpWorkTogether() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "seccentre", "sc-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "seccentre2", "sc-terms");
        String b = owner.bearer();
        SoftwareKey key = new SoftwareKey("app.meno.test", "https://app.meno.test");

        // Passkeys: none yet; register one; a challenge is used once; the same key twice is refused; a name is needed.
        call(get(PK), b).andExpect(status().isOk()).andExpect(jsonPath("$.configured").value(true)).andExpect(jsonPath("$.items.length()").value(0));
        String reg = register(b, key, "Office laptop");
        call(post(PK).contentType(MediaType.APPLICATION_JSON).content(reg.replace("Office laptop", " ")), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("label"));
        String reg2 = register(b, key, "Office laptop");
        call(post(PK).contentType(MediaType.APPLICATION_JSON).content(reg2), b).andExpect(status().isCreated()).andExpect(jsonPath("$.label").value("Office laptop"));
        call(post(PK).contentType(MediaType.APPLICATION_JSON).content(reg2), b).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("PASSKEY_CHALLENGE_INVALID"));
        call(post(PK).contentType(MediaType.APPLICATION_JSON).content(register(b, key, "Again")), b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PASSKEY_EXISTS"));
        call(get(PK), b).andExpect(jsonPath("$.items.length()").value(1));
        call(get(PK), other.bearer()).andExpect(jsonPath("$.items.length()").value(0));

        // The centre: score, coverage, administrators, sessions, policy, recommendations.
        call(get(SC), b).andExpect(status().isOk()).andExpect(jsonPath("$.checks.length()").value(6)).andExpect(jsonPath("$.coverage.adminsWithPasskey").value(1)).andExpect(jsonPath("$.coverage.adminPercent").value(100))
                .andExpect(jsonPath("$.checks[?(@.code=='ADMIN_PASSKEYS')].passed").value(org.hamcrest.Matchers.contains(true))).andExpect(jsonPath("$.checks[?(@.code=='STEP_UP')].passed").value(org.hamcrest.Matchers.contains(false)))
                .andExpect(jsonPath("$.recommendations[0]").value(org.hamcrest.Matchers.containsString("passkey check"))).andExpect(jsonPath("$.policy.saved").value(false)).andExpect(jsonPath("$.policy.passkeysAvailable").value(true))
                .andExpect(jsonPath("$.admins[0].passkeys").value(1)).andExpect(jsonPath("$.sessions.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1))).andExpect(jsonPath("$.score").value(org.hamcrest.Matchers.greaterThan(0)));
        call(get(SC), other.bearer()).andExpect(jsonPath("$.coverage.adminsWithPasskey").value(0)).andExpect(jsonPath("$.checks[?(@.code=='ADMIN_PASSKEYS')].passed").value(org.hamcrest.Matchers.contains(false)));

        // The first sign-in only records the device; a new device is alerted (a notice for the owner), no passkey needed while the policy is off.
        login(owner.email(), "BrowserOne/1.0", "10.1.1.5").andExpect(status().isOk());
        login(owner.email(), "BrowserOne/1.0", "10.1.1.77").andExpect(status().isOk());
        login(owner.email(), "BrowserTwo/2.0", "10.1.1.5").andExpect(status().isOk());
        call(get(SC + "/events"), b).andExpect(jsonPath("$.items[0].kind").value("NEW_DEVICE")).andExpect(jsonPath("$.items[0].device").value("BrowserTwo/2.0"));
        assertThat(TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from notification where tenant_id = ? and kind = 'NEW_DEVICE'", Long.class, owner.tenantId()))).isGreaterThanOrEqualTo(1L);

        // Policy: first save without If-Match, then with; a stale version conflicts.
        String saved = call(put(SC + "/policy").contentType(MediaType.APPLICATION_JSON).content("{\"alertNewDevice\":true,\"alertNewNetwork\":true,\"stepUpRisky\":true}"), b).andExpect(status().isOk()).andExpect(jsonPath("$.stepUpRisky").value(true)).andReturn().getResponse().getContentAsString();
        long version = ((Number) JsonPath.read(saved, "$.version")).longValue();
        call(put(SC + "/policy").contentType(MediaType.APPLICATION_JSON).content("{\"alertNewDevice\":true,\"alertNewNetwork\":true,\"stepUpRisky\":true}"), b).andExpect(status().isConflict());
        call(put(SC + "/policy").header("If-Match", "\"" + (version + 3) + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"alertNewDevice\":true,\"alertNewNetwork\":true,\"stepUpRisky\":true}"), b).andExpect(status().isConflict());
        call(get(SC), b).andExpect(jsonPath("$.checks[?(@.code=='STEP_UP')].passed").value(org.hamcrest.Matchers.contains(true))).andExpect(jsonPath("$.policy.version").value((int) version));

        // Step-up: a known device and network sign in as before; a new device must answer the passkey.
        login(owner.email(), "BrowserOne/1.0", "10.1.1.5").andExpect(status().isOk());
        String asked = login(owner.email(), "BrowserThree/3.0", "10.1.1.5").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH_STEP_UP_REQUIRED")).andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.rpId").value("app.meno.test")).andReturn().getResponse().getContentAsString();
        String cid = JsonPath.read(asked, "$.challengeId");
        String challenge = JsonPath.read(asked, "$.challenge");
        SoftwareKey.Signed good = key.sign(challenge);
        String step = "{\"challengeId\":\"%s\",\"credentialId\":\"%s\",\"clientDataJSON\":\"%s\",\"authenticatorData\":\"%s\",\"signature\":\"%s\"}";
        // A wrong answer (another site) fails and is on the log; a right answer signs in; the challenge is used once.
        SoftwareKey.Signed wrong = key.sign(challenge, "https://evil.test", true, 1);
        mvc.perform(post("/api/v1/auth/step-up").contentType(MediaType.APPLICATION_JSON).content(step.formatted(cid, wrong.credentialId(), wrong.clientDataJSON(), wrong.authenticatorData(), wrong.signature()))).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_STEP_UP_FAILED"));
        String asked2 = login(owner.email(), "BrowserThree/3.0", "10.1.1.5").andExpect(status().isUnauthorized()).andReturn().getResponse().getContentAsString();
        SoftwareKey.Signed ok = key.sign(JsonPath.read(asked2, "$.challenge"));
        String entered = mvc.perform(post("/api/v1/auth/step-up").contentType(MediaType.APPLICATION_JSON).content(step.formatted(JsonPath.read(asked2, "$.challengeId"), ok.credentialId(), ok.clientDataJSON(), ok.authenticatorData(), ok.signature())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isNotEmpty()).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(entered, "$.accessToken")).isNotBlank();
        mvc.perform(post("/api/v1/auth/step-up").contentType(MediaType.APPLICATION_JSON).content(step.formatted(JsonPath.read(asked2, "$.challengeId"), ok.credentialId(), ok.clientDataJSON(), ok.authenticatorData(), ok.signature()))).andExpect(status().isUnauthorized());
        // Now the device is known: no second step. A missing challenge is refused.
        login(owner.email(), "BrowserThree/3.0", "10.1.1.5").andExpect(status().isOk());
        mvc.perform(post("/api/v1/auth/step-up").contentType(MediaType.APPLICATION_JSON).content(step.formatted(UUID.randomUUID(), ok.credentialId(), ok.clientDataJSON(), ok.authenticatorData(), ok.signature()))).andExpect(status().isUnauthorized());
        call(get(SC + "/events?size=50"), b).andExpect(jsonPath("$.items[?(@.kind=='STEP_UP_FAILED')]").isNotEmpty()).andExpect(jsonPath("$.items[?(@.kind=='STEP_UP_PASSED')]").isNotEmpty()).andExpect(jsonPath("$.items[?(@.kind=='STEP_UP_ASKED')]").isNotEmpty())
                .andExpect(jsonPath("$.items[?(@.kind=='PASSKEY_ADDED')]").isNotEmpty());
        call(get(SC), b).andExpect(jsonPath("$.checks[?(@.code=='NO_FAILED_STEP_UP')].passed").value(org.hamcrest.Matchers.contains(false)));

        // A person with no passkey is alerted but never locked out by the step-up.
        String staff = staffEmail(owner, "BILLING_OPERATOR");
        login(staff, "StaffBrowser/1.0", "10.2.2.2").andExpect(status().isOk());
        login(staff, "StaffNewBrowser/1.0", "10.9.9.9").andExpect(status().isOk());

        // Sessions: the owner's live sessions are listed; one can be signed out; another business's is not found.
        String sessions = call(get(SC), b).andReturn().getResponse().getContentAsString();
        String family = JsonPath.read(sessions, "$.sessions[0].id");
        call(delete(SC + "/sessions/" + family), other.bearer()).andExpect(status().isNotFound());
        call(delete(SC + "/sessions/" + family), b).andExpect(status().isNoContent());
        call(delete(SC + "/sessions/" + family), b).andExpect(status().isNotFound());
        call(get(SC + "/events"), b).andExpect(jsonPath("$.items[?(@.kind=='SESSION_ENDED')]").isNotEmpty());

        // Remove the passkey: someone else's is not found.
        String id = JsonPath.read(call(get(PK), b).andReturn().getResponse().getContentAsString(), "$.items[0].id");
        call(delete(PK + "/" + id), other.bearer()).andExpect(status().isNotFound());
        call(delete(PK + "/" + id), b).andExpect(status().isNoContent());
        call(get(PK), b).andExpect(jsonPath("$.items.length()").value(0));

        // Other business: its own empty log; audit entries exist.
        call(get(SC + "/events"), other.bearer()).andExpect(jsonPath("$.totalItems").value(0));
        assertThat(TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and entity_type in ('PASSKEY', 'SECURITY_POLICY')", Long.class, owner.tenantId()))).isGreaterThanOrEqualTo(3L);
    }

    @Test
    void permissionsAreForOwnersAndAdministrators() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "secperm", "sc-terms");
        String billing = bearerOf(staffEmail(owner, "BILLING_OPERATOR"));
        String admin = bearerOf(staffEmail(owner, "ADMIN"));
        call(get(SC), "Bearer none").andExpect(status().isUnauthorized());
        for (String path : new String[] { SC, SC + "/events", SC + "/policy", PK }) {
            call(get(path), billing).andExpect(status().isForbidden());
        }
        call(post(PK + "/options"), billing).andExpect(status().isForbidden());
        call(put(SC + "/policy").contentType(MediaType.APPLICATION_JSON).content("{}"), billing).andExpect(status().isForbidden());
        call(delete(SC + "/sessions/" + UUID.randomUUID()), billing).andExpect(status().isForbidden());
        // An administrator sees the centre and has passkeys, but cannot change the policy or end sessions.
        call(get(SC), admin).andExpect(status().isOk()).andExpect(jsonPath("$.policy.canManage").value(false));
        call(get(PK), admin).andExpect(status().isOk());
        call(put(SC + "/policy").contentType(MediaType.APPLICATION_JSON).content("{}"), admin).andExpect(status().isForbidden());
        call(delete(SC + "/sessions/" + UUID.randomUUID()), admin).andExpect(status().isForbidden());
    }

    private String staffEmail(SignedUp owner, String role) {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode(PASS), "Staff " + role, Set.of(role), Instant.now())));
        return email;
    }

    private String bearerOf(String email) throws Exception {
        String res = login(email, "TestBrowser/1.0", "10.3.3.3").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
