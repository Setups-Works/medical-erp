package com.setupsworks.marunthagam.modules.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.greaterThan;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.platform.domain.PlatformUser;
import com.setupsworks.marunthagam.common.crypto.SoftwareKey;
import com.setupsworks.marunthagam.modules.platform.repository.PlatformUserRepository;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Privileged access (SEC-06) on PostgreSQL 17: hardware-key sign-in with a software key, just-in-time elevation, the
 * two-person rule through the real suspend endpoint, the break-glass account and its alert, and that a business token
 * gets nothing. Switches are reset after each test so other tests see the shipped defaults (everything off).
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=pri-terms",
        "meno.rate-limit.enabled=false",
        "meno.platform.bootstrap.email=Pri@Platform.test",
        "meno.platform.bootstrap.full-name=Priv Staff",
        "meno.platform.bootstrap.password=platform-pass-123",
        "meno.platform.webauthn.rp-id=staff.meno.test",
        "meno.platform.webauthn.origins=https://staff.meno.test"
})
@AutoConfigureMockMvc
class PrivilegedAccessIntegrationTest {

    private static final String P = "/api/v1/platform/privileged";
    private static final String AUTH = "/api/v1/platform/auth";
    private static final String PASS = "platform-pass-123";

    @Autowired
    MockMvc mvc;
    @Autowired
    PlatformUserRepository users;
    @Autowired
    PasswordEncoder encoder;
    @Autowired
    PlatformTransactionManager tx;
    @Autowired
    org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired
    com.setupsworks.marunthagam.modules.platform.service.BreakGlassReminderService reminders;

    private String login(String email) throws Exception {
        return "Bearer " + JsonPath.read(send(post(AUTH + "/login"), null, "{\"email\":\"" + email + "\",\"password\":\"" + PASS + "\"}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    private String staffA() throws Exception {
        return login("pri@platform.test");
    }

    /** A second staff member with every right (the bootstrap makes only the first). */
    private String staffB() throws Exception {
        String email = "second@platform.test";
        TenantContext.runAsSystem(() -> {
            new TransactionTemplate(tx).executeWithoutResult(s -> {
                if (users.findByEmail(email).isEmpty()) {
                    PlatformUser u = users.save(new PlatformUser(email, encoder.encode(PASS), "Second Staff", java.time.Instant.now()));
                    users.flush();
                    users.grantAll(u.getId());
                }
            });
        });
        return login(email);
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

    /** The first match of a filter path (JsonPath returns a list for filters). */
    @SuppressWarnings("unchecked")
    private static <T> T first(String json, String path) {
        return ((java.util.List<T>) JsonPath.read(json, path)).get(0);
    }

    private String etagOf(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getHeader("ETag");
    }

    private void setting(String token, String code, int value) throws Exception {
        String json = send(get(P + "/options"), token, null).andReturn().getResponse().getContentAsString();
        int version = ((Number) first(json, "$.settings[?(@.code=='" + code + "')].version")).intValue();
        send(put(P + "/settings/" + code).header("If-Match", "\"" + version + "\""), token, "{\"value\":" + value + "}")
                .andExpect(status().isOk());
    }

    private void resetSwitches(String token) throws Exception {
        for (String code : new String[] {"mfa_required", "elevation_enforced", "two_person_enforced"}) {
            String json = send(get(P + "/options"), token, null).andReturn().getResponse().getContentAsString();
            if (((Number) first(json, "$.settings[?(@.code=='" + code + "')].value")).intValue() == 1) {
                setting(token, code, 0);
            }
        }
    }

    @Test
    void aBusinessTokenAndASignedOutCallerGetNothing() throws Exception {
        SignedUp business = CrossTenantSupport.signUp(mvc, "priv", "pri-terms");
        for (String path : new String[] {"/options", "/overview", "/staff", "/actions", "/elevations", "/approvals", "/keys",
                "/break-glass/events"}) {
            send(get(P + path), business.bearer(), null).andExpect(status().is4xxClientError());
            send(get(P + path), null, null).andExpect(status().isUnauthorized());
        }
        send(post(P + "/elevations"), business.bearer(), "{\"actionCode\":\"TENANT_SUSPEND\",\"reason\":\"Need to look at things\"}")
                .andExpect(status().is4xxClientError());
        send(post(AUTH + "/mfa/keys/options"), business.bearer(), null).andExpect(status().is4xxClientError());
        send(post(AUTH + "/break-glass"), business.bearer(), "{\"email\":\"x@y.test\",\"password\":\"whatever-long-password-123\",\"reason\":\"Testing it\"}")
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shipsOffAndShowsTheGatedActions() throws Exception {
        String a = staffA();
        send(get(P + "/options"), a, null).andExpect(status().isOk()).andExpect(jsonPath("$.mfaRequired").value(false))
                .andExpect(jsonPath("$.elevationEnforced").value(false)).andExpect(jsonPath("$.twoPersonEnforced").value(false))
                .andExpect(jsonPath("$.webauthnConfigured").value(true))
                .andExpect(jsonPath("$.actions[*].code", hasItem("TENANT_SUSPEND")));
        send(get(P + "/overview"), a, null).andExpect(status().isOk()).andExpect(jsonPath("$.counts.staff", greaterThan(0)));
        // With the switches off a destructive action just works (the default).
        SignedUp biz = CrossTenantSupport.signUp(mvc, "off", "pri-terms");
        send(post("/api/v1/platform/customers/" + biz.tenantId() + "/suspend"), a, "{\"reason\":\"Test of the defaults\"}").andExpect(status().isOk());
        send(post("/api/v1/platform/customers/" + biz.tenantId() + "/resume"), a, "{\"reason\":\"Test of the defaults\"}").andExpect(status().isOk());
    }

    @Test
    void elevationNeedsAnotherPersonAndEndsOnItsOwn() throws Exception {
        String a = staffA();
        String b = staffB();
        // Ask; a second request for the same action is refused while one waits; bad input is refused.
        send(post(P + "/elevations"), a, "{\"actionCode\":\"TENANT_SUSPEND\",\"minutes\":2,\"reason\":\"Customer asked for a pause\"}")
                .andExpect(status().isBadRequest());
        send(post(P + "/elevations"), a, "{\"actionCode\":\"TENANT_SUSPEND\",\"reason\":\"short\"}").andExpect(status().isBadRequest());
        send(post(P + "/elevations"), a, "{\"actionCode\":\"NOPE\",\"reason\":\"Customer asked for a pause\"}").andExpect(status().isBadRequest());
        ResultActions made = send(post(P + "/elevations"), a, "{\"actionCode\":\"TENANT_SUSPEND\",\"minutes\":30,\"reason\":\"Customer asked for a pause\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING"));
        String id = JsonPath.read(made.andReturn().getResponse().getContentAsString(), "$.id");
        String v = etagOf(made);
        send(post(P + "/elevations"), a, "{\"actionCode\":\"TENANT_SUSPEND\",\"reason\":\"Customer asked for a pause\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRIVILEGED_REQUEST_PENDING"));
        // Not your own request; a refusal needs a note; more minutes than asked is refused.
        send(post(P + "/elevations/" + id + "/decision").header("If-Match", v), a, "{\"approve\":true}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PRIVILEGED_SELF_APPROVAL"));
        send(post(P + "/elevations/" + id + "/decision").header("If-Match", v), b, "{\"approve\":false}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRIVILEGED_NOTE_REQUIRED"));
        send(post(P + "/elevations/" + id + "/decision").header("If-Match", v), b, "{\"approve\":true,\"minutes\":60}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRIVILEGED_MINUTES_INVALID"));
        send(post(P + "/elevations/" + id + "/decision"), b, "{\"approve\":true}").andExpect(status().isPreconditionRequired());
        send(post(P + "/elevations/" + id + "/decision").header("If-Match", "\"99\""), b, "{\"approve\":true}").andExpect(status().isConflict());
        ResultActions ok = send(post(P + "/elevations/" + id + "/decision").header("If-Match", v), b, "{\"approve\":true,\"minutes\":15}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED")).andExpect(jsonPath("$.decidedByName").value("Second Staff"))
                .andExpect(header().exists("ETag"));
        send(post(P + "/elevations/" + id + "/decision").header("If-Match", etagOf(ok)), b, "{\"approve\":true}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRIVILEGED_REQUEST_CLOSED"));
        send(get(P + "/elevations?status=APPROVED"), a, null).andExpect(jsonPath("$.items[*].id", hasItem(id)));
        send(get(P + "/elevations?status=BOGUS"), a, null).andExpect(status().isBadRequest());
        // It can be ended early, and only once.
        send(post(P + "/elevations/" + id + "/revoke").header("If-Match", etagOf(ok)), b, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVOKED"));
        send(post(P + "/elevations/" + id + "/revoke").header("If-Match", "\"4\""), b, null).andExpect(status().isConflict());
        // A waiting request can be withdrawn by its owner only.
        ResultActions again = send(post(P + "/elevations"), b, "{\"actionCode\":\"SUPPORT_SESSION\",\"reason\":\"Look at a customer's setup\"}").andExpect(status().isCreated());
        String id2 = JsonPath.read(again.andReturn().getResponse().getContentAsString(), "$.id");
        send(post(P + "/elevations/" + id2 + "/cancel").header("If-Match", etagOf(again)), a, null).andExpect(status().isForbidden());
        send(post(P + "/elevations/" + id2 + "/cancel").header("If-Match", etagOf(again)), b, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void whenSwitchedOnADestructiveActionNeedsElevationAndASecondPerson() throws Exception {
        String a = staffA();
        String b = staffB();
        SignedUp biz = CrossTenantSupport.signUp(mvc, "gate", "pri-terms");
        String suspend = "/api/v1/platform/customers/" + biz.tenantId() + "/suspend";
        try {
            setting(a, "elevation_enforced", 1);
            setting(a, "two_person_enforced", 1);
            // 1. No elevation yet.
            send(post(suspend), a, "{\"reason\":\"Unpaid for 60 days\"}").andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("PRIVILEGED_ELEVATION_REQUIRED"));
            ResultActions made = send(post(P + "/elevations"), a, "{\"actionCode\":\"TENANT_SUSPEND\",\"minutes\":30,\"reason\":\"Unpaid for 60 days\"}").andExpect(status().isCreated());
            String eid = JsonPath.read(made.andReturn().getResponse().getContentAsString(), "$.id");
            send(post(P + "/elevations/" + eid + "/decision").header("If-Match", etagOf(made)), b, "{\"approve\":true}").andExpect(status().isOk());
            // 2. Elevated, but a destructive action also needs a second person's approval.
            send(post(suspend), a, "{\"reason\":\"Unpaid for 60 days\"}").andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("PRIVILEGED_APPROVAL_REQUIRED"));
            send(post(P + "/approvals"), a, "{\"actionCode\":\"TENANT_RESUME\",\"subjectId\":\"" + biz.tenantId() + "\",\"reason\":\"Not a destructive one\"}")
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRIVILEGED_ACTION_NO_SECOND_PERSON"));
            send(post(P + "/approvals"), a, "{\"actionCode\":\"TENANT_SUSPEND\",\"subjectId\":\"" + java.util.UUID.randomUUID() + "\",\"reason\":\"Unpaid for 60 days\"}")
                    .andExpect(status().isNotFound());
            ResultActions ask = send(post(P + "/approvals"), a, "{\"actionCode\":\"TENANT_SUSPEND\",\"subjectId\":\"" + biz.tenantId() + "\",\"reason\":\"Unpaid for 60 days\"}")
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.subjectLabel").isNotEmpty());
            String pid = JsonPath.read(ask.andReturn().getResponse().getContentAsString(), "$.id");
            // Waiting is not enough, and you can't approve your own.
            send(post(suspend), a, "{\"reason\":\"Unpaid for 60 days\"}").andExpect(status().isConflict());
            send(post(P + "/approvals/" + pid + "/decision").header("If-Match", etagOf(ask)), a, "{\"approve\":true}")
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PRIVILEGED_SELF_APPROVAL"));
            send(post(P + "/approvals/" + pid + "/decision").header("If-Match", etagOf(ask)), b, "{\"approve\":true,\"note\":\"Checked the invoices\"}")
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED")).andExpect(jsonPath("$.validUntil").isNotEmpty());
            // 3. Now it goes through, once; the approval is used up.
            send(post(suspend), a, "{\"reason\":\"Unpaid for 60 days\"}").andExpect(status().isOk());
            send(get(P + "/approvals?status=USED"), a, null).andExpect(jsonPath("$.items", hasSize(1)));
            // Resume needs elevation only (not destructive): the same elevation is for SUSPEND, so resume is refused.
            send(post("/api/v1/platform/customers/" + biz.tenantId() + "/resume"), a, "{\"reason\":\"Paid up now\"}")
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PRIVILEGED_ELEVATION_REQUIRED"));
            // Every step is in the change log.
            send(get("/api/v1/platform/releases/changes"), a, null).andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[*].action", hasItem("APPROVAL_APPROVE")));
        } finally {
            resetSwitches(a);
        }
    }

    @Test
    void switchesHaveSafetyChecksAndRanges() throws Exception {
        String a = staffA();
        String json = send(get(P + "/options"), a, null).andReturn().getResponse().getContentAsString();
        int v = ((Number) first(json, "$.settings[?(@.code=='elevation_max_minutes')].version")).intValue();
        send(put(P + "/settings/elevation_max_minutes").header("If-Match", "\"" + v + "\""), a, "{\"value\":1}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRIVILEGED_SETTING_RANGE"));
        send(put(P + "/settings/nope_setting").header("If-Match", "\"1\""), a, "{\"value\":1}").andExpect(status().isNotFound());
        // Keys can't be required before you hold one yourself.
        int mv = ((Number) first(json, "$.settings[?(@.code=='mfa_required')].version")).intValue();
        send(put(P + "/settings/mfa_required").header("If-Match", "\"" + mv + "\""), a, "{\"value\":1}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRIVILEGED_MFA_NEEDS_OWN_KEY"));
        // Only a destructive action can need a second person.
        String acts = send(get(P + "/actions"), a, null).andReturn().getResponse().getContentAsString();
        int av = ((Number) first(acts, "$.items[?(@.code=='SUPPORT_SESSION')].version")).intValue();
        send(put(P + "/actions/SUPPORT_SESSION").header("If-Match", "\"" + av + "\""), a, "{\"elevationRequired\":true,\"twoPerson\":true}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRIVILEGED_ACTION_NOT_DESTRUCTIVE"));
        send(put(P + "/actions/SUPPORT_SESSION").header("If-Match", "\"" + av + "\""), a, "{\"elevationRequired\":false,\"twoPerson\":false}")
                .andExpect(status().isOk());
        send(put(P + "/actions/SUPPORT_SESSION").header("If-Match", "\"" + (av + 1) + "\""), a, "{\"elevationRequired\":true,\"twoPerson\":false}")
                .andExpect(status().isOk());
    }

    @Test
    void aHardwareKeyIsRegisteredAndRequiredAtSignIn() throws Exception {
        String a = staffA();
        SoftwareKey key = new SoftwareKey("staff.meno.test", "https://staff.meno.test");
        try {
            // Register: options, then the key's answer.
            String opt = send(post(AUTH + "/mfa/keys/options"), a, null).andExpect(status().isOk())
                    .andExpect(jsonPath("$.publicKey.rp.id").value("staff.meno.test")).andReturn().getResponse().getContentAsString();
            String challengeId = JsonPath.read(opt, "$.challengeId");
            String challenge = JsonPath.read(opt, "$.publicKey.challenge");
            SoftwareKey.Created made = key.create(challenge);
            String reg = "{\"challengeId\":\"" + challengeId + "\",\"label\":\"Desk key\",\"clientDataJSON\":\"" + made.clientDataJSON()
                    + "\",\"attestationObject\":\"" + made.attestationObject() + "\"}";
            send(post(AUTH + "/mfa/keys"), a, reg).andExpect(status().isCreated()).andExpect(jsonPath("$.label").value("Desk key"));
            // A challenge is used once.
            send(post(AUTH + "/mfa/keys"), a, reg).andExpect(status().isUnauthorized());
            send(get(AUTH + "/mfa/keys"), a, null).andExpect(jsonPath("$.items", hasSize(1)));
            send(get(P + "/keys"), a, null).andExpect(jsonPath("$.items[0].staffName").value("Priv Staff"));
            // The same key can't be added twice.
            String opt2 = send(post(AUTH + "/mfa/keys/options"), a, null).andReturn().getResponse().getContentAsString();
            SoftwareKey.Created dup = key.create(JsonPath.read(opt2, "$.publicKey.challenge"));
            send(post(AUTH + "/mfa/keys"), a, "{\"challengeId\":\"" + JsonPath.read(opt2, "$.challengeId") + "\",\"label\":\"Again\",\"clientDataJSON\":\""
                    + dup.clientDataJSON() + "\",\"attestationObject\":\"" + dup.attestationObject() + "\"}")
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRIVILEGED_KEY_EXISTS"));

            // Sign in now needs the key: the password alone gives no token.
            String step1 = send(post(AUTH + "/login"), null, "{\"email\":\"pri@platform.test\",\"password\":\"" + PASS + "\"}")
                    .andExpect(status().isOk()).andExpect(jsonPath("$.mfaRequired").value(true)).andExpect(jsonPath("$.accessToken").doesNotExist())
                    .andReturn().getResponse().getContentAsString();
            String cid = JsonPath.read(step1, "$.mfa.challengeId");
            SoftwareKey.Signed signed = key.sign(JsonPath.read(step1, "$.mfa.challenge"));
            String verify = "{\"challengeId\":\"" + cid + "\",\"credentialId\":\"" + signed.credentialId() + "\",\"clientDataJSON\":\"" + signed.clientDataJSON()
                    + "\",\"authenticatorData\":\"" + signed.authenticatorData() + "\",\"signature\":\"" + signed.signature() + "\"}";
            String token = JsonPath.read(send(post(AUTH + "/mfa/verify"), null, verify).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(), "$.accessToken");
            send(get(P + "/options"), "Bearer " + token, null).andExpect(jsonPath("$.hardwareKeySession").value(true));
            // The answer works once only, and a wrong signature is refused.
            send(post(AUTH + "/mfa/verify"), null, verify).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("PLATFORM_MFA_FAILED"));
            String step2 = send(post(AUTH + "/login"), null, "{\"email\":\"pri@platform.test\",\"password\":\"" + PASS + "\"}").andReturn().getResponse().getContentAsString();
            SoftwareKey other = new SoftwareKey("staff.meno.test", "https://staff.meno.test");
            SoftwareKey.Signed forged = other.sign(JsonPath.read(step2, "$.mfa.challenge"));
            send(post(AUTH + "/mfa/verify"), null, "{\"challengeId\":\"" + JsonPath.read(step2, "$.mfa.challengeId") + "\",\"credentialId\":\"" + signed.credentialId()
                    + "\",\"clientDataJSON\":\"" + forged.clientDataJSON() + "\",\"authenticatorData\":\"" + forged.authenticatorData() + "\",\"signature\":\"" + forged.signature() + "\"}")
                    .andExpect(status().isUnauthorized());

            // Keys required: with a key session the switch can go on; without one the changes are refused (step-up).
            String hw = "Bearer " + token;
            setting(hw, "mfa_required", 1);
            String pwOnly = "Bearer " + JsonPath.read(completeSignIn(key, "pri@platform.test").getContentAsString(), "$.accessToken");
            send(get(P + "/options"), pwOnly, null).andExpect(jsonPath("$.mfaRequired").value(true));
            // Your only key can't be removed while keys are required.
            String keyId = JsonPath.read(send(get(AUTH + "/mfa/keys"), pwOnly, null).andReturn().getResponse().getContentAsString(), "$.items[0].id");
            send(delete(AUTH + "/mfa/keys/" + keyId), pwOnly, null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRIVILEGED_LAST_KEY"));
            // A staff member with no key gets a token that can only register one.
            String b = staffBNoKeySession();
            send(get(P + "/options"), b, null).andExpect(status().isForbidden());
            send(post(AUTH + "/mfa/keys/options"), b, null).andExpect(status().isOk());
            setting(pwOnly, "mfa_required", 0);
            send(delete(AUTH + "/mfa/keys/" + keyId), pwOnly, null).andExpect(status().isNoContent());
            send(get(AUTH + "/mfa/keys"), a, null).andExpect(jsonPath("$.items", hasSize(0)));
        } finally {
            // Leave the account as found: no key, nothing required.
            String t = null;
            try {
                t = staffA();
            } catch (AssertionError | RuntimeException e) {
                // Still key-protected: the test failed midway; the next run starts from a clean database.
            }
            if (t != null) {
                resetSwitches(t);
            }
        }
    }

    private org.springframework.mock.web.MockHttpServletResponse completeSignIn(SoftwareKey key, String email) throws Exception {
        String step = send(post(AUTH + "/login"), null, "{\"email\":\"" + email + "\",\"password\":\"" + PASS + "\"}").andReturn().getResponse().getContentAsString();
        SoftwareKey.Signed s = key.sign(JsonPath.read(step, "$.mfa.challenge"));
        return send(post(AUTH + "/mfa/verify"), null, "{\"challengeId\":\"" + JsonPath.read(step, "$.mfa.challengeId") + "\",\"credentialId\":\"" + s.credentialId()
                + "\",\"clientDataJSON\":\"" + s.clientDataJSON() + "\",\"authenticatorData\":\"" + s.authenticatorData() + "\",\"signature\":\"" + s.signature() + "\"}")
                .andExpect(status().isOk()).andReturn().getResponse();
    }

    private String staffBNoKeySession() throws Exception {
        staffB();
        String json = send(post(AUTH + "/login"), null, "{\"email\":\"second@platform.test\",\"password\":\"" + PASS + "\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.enrolmentRequired").value(true)).andExpect(jsonPath("$.staff.permissions", hasSize(0)))
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(json, "$.accessToken");
    }

    @Test
    void breakGlassIsSealedAlertedAndReviewed() throws Exception {
        String a = staffA();
        String b = staffB();
        String password = "a-very-long-sealed-break-glass-password";
        send(post(P + "/break-glass/accounts"), a, "{\"email\":\"emergency@platform.test\",\"fullName\":\"Emergency\",\"password\":\"short\"}")
                .andExpect(status().isBadRequest());
        send(post(P + "/break-glass/accounts"), a, "{\"email\":\"emergency@platform.test\",\"fullName\":\"Emergency\",\"password\":\"" + password + "\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.breakGlass").value(true));
        send(post(P + "/break-glass/accounts"), a, "{\"email\":\"emergency@platform.test\",\"fullName\":\"Emergency\",\"password\":\"" + password + "\"}")
                .andExpect(status().isConflict());
        // It cannot sign in the normal way, and says nothing that gives it away.
        send(post(AUTH + "/login"), null, "{\"email\":\"emergency@platform.test\",\"password\":\"" + password + "\"}")
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("PLATFORM_INVALID_CREDENTIALS"));
        // A normal staff member can't use the emergency door.
        send(post(AUTH + "/break-glass"), null, "{\"email\":\"pri@platform.test\",\"password\":\"" + PASS + "\",\"reason\":\"Pretending to be urgent\"}")
                .andExpect(status().isUnauthorized());
        send(post(AUTH + "/break-glass"), null, "{\"email\":\"emergency@platform.test\",\"password\":\"wrong-wrong-wrong-wrong\",\"reason\":\"The console is down\"}")
                .andExpect(status().isUnauthorized());
        send(post(AUTH + "/break-glass"), null, "{\"email\":\"emergency@platform.test\",\"password\":\"" + password + "\",\"reason\":\"short\"}")
                .andExpect(status().isBadRequest());
        send(get(P + "/break-glass/events"), a, null).andExpect(jsonPath("$.items", hasSize(0)));

        String json = send(post(AUTH + "/break-glass"), null, "{\"email\":\"emergency@platform.test\",\"password\":\"" + password
                + "\",\"reason\":\"Nobody can sign in and a customer is down\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresIn").value(1800)).andReturn().getResponse().getContentAsString();
        String bg = "Bearer " + JsonPath.read(json, "$.accessToken");
        // Alert (CRITICAL), event, and the change log.
        send(get("/api/v1/platform/security/alerts?status=OPEN"), a, null).andExpect(jsonPath("$.items[?(@.ruleCode=='BREAK_GLASS')].severity", hasItem("CRITICAL")));
        String events = send(get(P + "/break-glass/events"), a, null).andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].reason").value("Nobody can sign in and a customer is down")).andReturn().getResponse().getContentAsString();
        String eid = JsonPath.read(events, "$.items[0].id");
        int ev = ((Number) JsonPath.read(events, "$.items[0].version")).intValue();
        // The break-glass session has every right but asks for no elevation.
        send(post(P + "/elevations"), bg, "{\"actionCode\":\"TENANT_SUSPEND\",\"reason\":\"Should not be needed\"}").andExpect(status().isConflict());
        // Review: not by the account itself; a note is required; once only.
        send(post(P + "/break-glass/events/" + eid + "/review").header("If-Match", "\"" + ev + "\""), bg, "{\"note\":\"Reviewing my own use\"}")
                .andExpect(status().isForbidden());
        send(post(P + "/break-glass/events/" + eid + "/review").header("If-Match", "\"" + ev + "\""), b, "{\"note\":\"x\"}").andExpect(status().isBadRequest());
        send(post(P + "/break-glass/events/" + eid + "/review").header("If-Match", "\"" + ev + "\""), b, "{\"note\":\"Checked the log: a real outage, handled.\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.reviewedByName").value("Second Staff"));
        send(post(P + "/break-glass/events/" + eid + "/review").header("If-Match", "\"" + (ev + 1) + "\""), b, "{\"note\":\"Checked the log again please\"}")
                .andExpect(status().isConflict());
        // Switched off, it can't be used.
        String acc = first(send(get(P + "/staff"), a, null).andReturn().getResponse().getContentAsString(), "$.items[?(@.breakGlass==true)].id");
        send(put(P + "/break-glass/accounts/" + acc), a, "{\"active\":false}").andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        send(post(AUTH + "/break-glass"), null, "{\"email\":\"emergency@platform.test\",\"password\":\"" + password + "\",\"reason\":\"Trying again later\"}")
                .andExpect(status().isForbidden());
    }

    @Test
    void anUnreviewedBreakGlassUseIsRemindedUntilItIsReviewed() throws Exception {
        String a = staffA();
        String b = staffB();
        String password = "another-long-sealed-break-glass-password";
        send(post(P + "/break-glass/accounts"), a, "{\"email\":\"reminder@platform.test\",\"fullName\":\"Reminder\",\"password\":\"" + password + "\"}").andExpect(status().isCreated());
        String json = send(post(AUTH + "/break-glass"), null, "{\"email\":\"reminder@platform.test\",\"password\":\"" + password + "\",\"reason\":\"Reminder test of an urgent use\"}").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(json).contains("accessToken");
        send(get(P + "/options"), a, null).andExpect(jsonPath("$.settings[?(@.code=='break_glass_review_hours')].value", hasItem(24)));
        // Too soon: nothing.
        assertThat((int) TenantContext.callAsSystem(() -> reminders.remind())).isZero();
        // Past the wait and still unreviewed: one HIGH alert, then quiet until the next interval.
        TenantContext.runAsSystem(() -> jdbc.update("update break_glass_event set at = now() - interval '25 hours' where reason = 'Reminder test of an urgent use'"));
        assertThat((int) TenantContext.callAsSystem(() -> reminders.remind())).isEqualTo(1);
        assertThat((int) TenantContext.callAsSystem(() -> reminders.remind())).isZero();
        send(get("/api/v1/platform/security/alerts?status=OPEN"), a, null).andExpect(jsonPath("$.items[?(@.ruleCode=='BREAK_GLASS_UNREVIEWED')].severity", hasItem("HIGH")));
        TenantContext.runAsSystem(() -> jdbc.update("update break_glass_event set reminded_at = now() - interval '25 hours' where reason = 'Reminder test of an urgent use'"));
        assertThat((int) TenantContext.callAsSystem(() -> reminders.remind())).isEqualTo(1);
        // Reviewed: no more reminders. A review by someone else is what stops them.
        String events = send(get(P + "/break-glass/events"), a, null).andReturn().getResponse().getContentAsString();
        String eid = first(events, "$.items[?(@.reason=='Reminder test of an urgent use')].id");
        int ev = ((Number) first(events, "$.items[?(@.reason=='Reminder test of an urgent use')].version")).intValue();
        send(post(P + "/break-glass/events/" + eid + "/review").header("If-Match", "\"" + ev + "\""), b, "{\"note\":\"Checked the log: handled.\"}").andExpect(status().isOk());
        TenantContext.runAsSystem(() -> jdbc.update("update break_glass_event set reminded_at = now() - interval '25 hours' where reason = 'Reminder test of an urgent use'"));
        assertThat((int) TenantContext.callAsSystem(() -> reminders.remind())).isZero();
        // A limit of 0 switches the reminder off.
        TenantContext.runAsSystem(() -> jdbc.update("update break_glass_event set reviewed_by = null, reviewed_at = null where reason = 'Reminder test of an urgent use'"));
        setting(a, "break_glass_review_hours", 0);
        assertThat((int) TenantContext.callAsSystem(() -> reminders.remind())).isZero();
        setting(a, "break_glass_review_hours", 24);
        // Leave the shared state as found for the other tests.
        TenantContext.runAsSystem(() -> jdbc.update("delete from break_glass_event where reason = 'Reminder test of an urgent use'"));
        String acc = first(send(get(P + "/staff"), a, null).andReturn().getResponse().getContentAsString(), "$.items[?(@.email=='reminder@platform.test')].id");
        send(put(P + "/break-glass/accounts/" + acc), a, "{\"active\":false}").andExpect(status().isOk());
    }

    @Test
    void breakGlassPassesTheGates() throws Exception {
        String a = staffA();
        staffB();
        String password = "another-long-sealed-break-glass-secret";
        send(post(P + "/break-glass/accounts"), a, "{\"email\":\"bg2@platform.test\",\"fullName\":\"Emergency Two\",\"password\":\"" + password + "\"}")
                .andExpect(status().isCreated());
        SignedUp biz = CrossTenantSupport.signUp(mvc, "bgate", "pri-terms");
        try {
            setting(a, "elevation_enforced", 1);
            setting(a, "two_person_enforced", 1);
            send(post("/api/v1/platform/customers/" + biz.tenantId() + "/suspend"), a, "{\"reason\":\"Needs the gates\"}").andExpect(status().isForbidden());
            String bg = "Bearer " + JsonPath.read(send(post(AUTH + "/break-glass"), null, "{\"email\":\"bg2@platform.test\",\"password\":\"" + password
                    + "\",\"reason\":\"Fraud in progress, acting now\"}").andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.accessToken");
            send(post("/api/v1/platform/customers/" + biz.tenantId() + "/suspend"), bg, "{\"reason\":\"Fraud in progress\"}").andExpect(status().isOk());
            send(get("/api/v1/platform/releases/changes"), a, null).andExpect(jsonPath("$.items[*].action", hasItem("BREAK_GLASS_ACTION")));
        } finally {
            resetSwitches(a);
        }
    }
}
