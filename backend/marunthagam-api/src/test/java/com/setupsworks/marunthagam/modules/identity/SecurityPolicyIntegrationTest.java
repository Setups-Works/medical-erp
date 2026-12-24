package com.setupsworks.marunthagam.modules.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.crypto.SoftwareKey;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.api.PasswordAccounts;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import jakarta.servlet.http.Cookie;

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

/** Tenant security policies (PLT-35) and field protection (PLT-36) on PostgreSQL 17: password rules, idle and total session limits, passkey-only roles, counter device binding, PAN sealing, masking and key rotation. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=sp-terms",
        "meno.identity.webauthn.rp-id=app.meno.test",
        "meno.identity.webauthn.origins=https://app.meno.test",
        "meno.security.vault.wrapping-keyring=k1:MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=;k2:QUJDREVGR0hJSktMTU5PUFFSU1RVVldYWVowMTIzNDU=",
        "meno.security.vault.key-id=k2",
        "meno.payment.vault.wrapping-keyring=p1:YWJjZGVmZ2hpamtsbW5vcHFyc3R1dnd4eXowMTIzNDU=",
        "meno.payment.vault.key-id=p1"
})
@AutoConfigureMockMvc
class SecurityPolicyIntegrationTest {

    private static final String URL = "/api/v1/security-policy";
    private static final String PASS = "tenant-pass-123";
    private static final String KEYRING = "k1:MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=;k2:QUJDREVGR0hJSktMTU5PUFFSU1RVVldYWVowMTIzNDU=";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AppUserRepository users;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private PasswordAccounts passwords;

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer) throws Exception {
        return mvc.perform(req.header("Authorization", bearer));
    }

    private ResultActions login(String email, String device) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).header("User-Agent", device).with(r -> {
            r.setRemoteAddr("10.4.4.4");
            return r;
        }).content("{\"identifier\":\"%s\",\"password\":\"%s\"}".formatted(email, PASS)));
    }

    private void change(SignedUp who, String password) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            passwords.changePassword(who.userId(), password);
            return null;
        });
    }

    private String staff(SignedUp owner, String role) {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode(PASS), "Staff " + role, Set.of(role), Instant.now())));
        return email;
    }

    private String bearer(String email) throws Exception {
        return "Bearer " + JsonPath.read(login(email, "StaffBrowser/1.0").andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    private static String body(int length, boolean upper, boolean digit, boolean symbol, int idle, int session, String roles, int grace, boolean bind) {
        return "{\"minPasswordLength\":%d,\"requireUpper\":%s,\"requireLower\":false,\"requireDigit\":%s,\"requireSymbol\":%s,\"idleMinutes\":%d,\"sessionMaxHours\":%d,\"mfaRoles\":%s,\"mfaGraceDays\":%d,\"bindCounterDevices\":%s}".formatted(length, upper, digit, symbol, idle, session, roles, grace, bind);
    }

    @Test
    void thePolicyIsSavedCheckedAndEnforcedWhereItActs() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "secpol", "sp-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "secpol2", "sp-terms");
        String b = owner.bearer();

        call(get(URL), b).andExpect(status().isOk()).andExpect(jsonPath("$.saved").value(false)).andExpect(jsonPath("$.minPasswordLength").value(10)).andExpect(jsonPath("$.idleMinutes").value(0)).andExpect(jsonPath("$.passkeysConfigured").value(true))
                .andExpect(jsonPath("$.roleOptions[?(@.code=='OWNER')]").exists()).andExpect(jsonPath("$.canManage").value(true));

        // Rules.
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(7, false, false, false, 0, 0, "[]", 7, false)), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("minPasswordLength"));
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(12, false, false, false, 3, 0, "[]", 7, false)), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("idleMinutes"));
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(12, false, false, false, 0, 800, "[]", 7, false)), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("sessionMaxHours"));
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(12, false, false, false, 0, 0, "[]", 31, false)), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("mfaGraceDays"));
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(12, false, false, false, 0, 0, "[\"BILLING_OPERATOR\"]", 7, false)), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("mfaRoles"));

        // Password rules apply when a password is set; without a saved policy only the standard length does.
        change(owner, "abcdefghij");
        String saved = call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(12, true, true, true, 0, 0, "[]", 7, false)), b).andExpect(status().isOk()).andExpect(jsonPath("$.saved").value(true)).andExpect(jsonPath("$.minPasswordLength").value(12)).andReturn().getResponse().getContentAsString();
        long version = ((Number) JsonPath.read(saved, "$.version")).longValue();
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(12, true, true, true, 0, 0, "[]", 7, false)), b).andExpect(status().isConflict());
        call(put(URL).header("If-Match", "\"" + (version + 4) + "\"").contentType(MediaType.APPLICATION_JSON).content(body(12, true, true, true, 0, 0, "[]", 7, false)), b).andExpect(status().isConflict());
        assertThatThrownBy(() -> change(owner, "short")).isInstanceOf(MarunthagamException.class).hasMessageContaining("at least 12");
        assertThatThrownBy(() -> change(owner, "alllowercase12!")).isInstanceOf(MarunthagamException.class).hasMessageContaining("upper-case");
        assertThatThrownBy(() -> change(owner, "NoDigitsHere!!!")).isInstanceOf(MarunthagamException.class).hasMessageContaining("digit");
        assertThatThrownBy(() -> change(owner, "NoSymbols12345")).isInstanceOf(MarunthagamException.class).hasMessageContaining("symbol");
        change(owner, "Good-Password-123");
        change(other, "abcdefghij");

        // Session limits are held at the refresh: idle, then total length.
        call(put(URL).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content(body(12, false, false, false, 5, 1, "[]", 7, false)), b).andExpect(status().isOk());
        String ownerEmail = owner.email();
        TenantContext.runAsSystem(() -> jdbc.update("update app_user set password_hash = ? where id = ?", passwordEncoder.encode(PASS), owner.userId()));
        Cookie cookie = login(ownerEmail, "LimitBrowser/1.0").andExpect(status().isOk()).andReturn().getResponse().getCookie("meno_refresh");
        mvc.perform(post("/api/v1/auth/refresh").cookie(cookie)).andExpect(status().isOk());
        Cookie fresh = login(ownerEmail, "LimitBrowser/1.0").andReturn().getResponse().getCookie("meno_refresh");
        TenantContext.runAsSystem(() -> jdbc.update("update refresh_token set created_at = now() - interval '10 minutes', expires_at = now() + interval '1 day' where user_id = ? and revoked_at is null", owner.userId()));
        mvc.perform(post("/api/v1/auth/refresh").cookie(fresh)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH_SESSION_IDLE"));
        Cookie first = login(ownerEmail, "LimitBrowser/1.0").andReturn().getResponse().getCookie("meno_refresh");
        Cookie long1 = mvc.perform(post("/api/v1/auth/refresh").cookie(first)).andExpect(status().isOk()).andReturn().getResponse().getCookie("meno_refresh");
        // The newest token was used a minute ago (not idle) but the sign-in began two hours back: over the one-hour limit.
        TenantContext.runAsSystem(() -> jdbc.update("update refresh_token set created_at = now() - interval '2 hours' where user_id = ? and revoked_at is not null and created_at > now() - interval '1 minute'", owner.userId()));
        TenantContext.runAsSystem(() -> jdbc.update("update refresh_token set created_at = now() - interval '1 minute' where user_id = ? and revoked_at is null", owner.userId()));
        mvc.perform(post("/api/v1/auth/refresh").cookie(long1)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH_SESSION_TOO_LONG"));
        // No limit once switched off.
        String v2 = JsonPath.read(call(get(URL), b).andReturn().getResponse().getContentAsString(), "$.version").toString();
        call(put(URL).header("If-Match", "\"" + v2 + "\"").contentType(MediaType.APPLICATION_JSON).content(body(12, false, false, false, 0, 0, "[]", 7, false)), b).andExpect(status().isOk());

        // Another business keeps the standard policy.
        call(get(URL), other.bearer()).andExpect(jsonPath("$.saved").value(false)).andExpect(jsonPath("$.minPasswordLength").value(10));
        assertThat(TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and entity_type = 'SECURITY_POLICY_SETTING'", Long.class, owner.tenantId()))).isGreaterThanOrEqualTo(3L);
    }

    @Test
    void aPasskeyOnlyRoleMustRegisterOneAndThenSignsInWithIt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "secmfa", "sp-terms");
        String b = owner.bearer();
        String admin = staff(owner, "ADMIN");
        String adminBearer = bearer(admin);
        call(get(URL), adminBearer).andExpect(status().isOk());
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(12, false, false, false, 0, 0, "[\"ADMIN\"]", 0, false)), b).andExpect(status().isOk()).andExpect(jsonPath("$.mfaRoles[0]").value("ADMIN"));
        // No passkey yet and no grace: everything but the passkey pages and sign-in is closed.
        call(get(URL), adminBearer).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AUTH_MFA_SETUP_REQUIRED"));
        call(get("/api/v1/security/passkeys"), adminBearer).andExpect(status().isOk());
        call(get("/api/v1/security-centre"), adminBearer).andExpect(status().isOk());
        // The owner is not of that role.
        call(get(URL), b).andExpect(status().isOk());
        SoftwareKey key = new SoftwareKey("app.meno.test", "https://app.meno.test");
        String opt = call(post("/api/v1/security/passkeys/options"), adminBearer).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        SoftwareKey.Created made = key.create(JsonPath.read(opt, "$.publicKey.challenge"));
        call(post("/api/v1/security/passkeys").contentType(MediaType.APPLICATION_JSON).content("{\"challengeId\":\"%s\",\"label\":\"Admin key\",\"clientDataJSON\":\"%s\",\"attestationObject\":\"%s\"}".formatted(JsonPath.read(opt, "$.challengeId"), made.clientDataJSON(), made.attestationObject())), adminBearer).andExpect(status().isCreated());
        call(get(URL), adminBearer).andExpect(status().isOk());
        // From now on the role signs in with the passkey every time, even from a known device.
        String asked = login(admin, "StaffBrowser/1.0").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH_STEP_UP_REQUIRED")).andReturn().getResponse().getContentAsString();
        SoftwareKey.Signed ok = key.sign(JsonPath.read(asked, "$.challenge"));
        mvc.perform(post("/api/v1/auth/step-up").contentType(MediaType.APPLICATION_JSON).content("{\"challengeId\":\"%s\",\"credentialId\":\"%s\",\"clientDataJSON\":\"%s\",\"authenticatorData\":\"%s\",\"signature\":\"%s\"}".formatted(JsonPath.read(asked, "$.challengeId"), ok.credentialId(), ok.clientDataJSON(), ok.authenticatorData(), ok.signature())))
                .andExpect(status().isOk());
    }

    @Test
    void billsNeedARegisteredDeviceWhenBoundAndPanIsSealedMaskedAndRotated() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "secdata", "sp-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "secdata2", "sp-terms");
        String b = owner.bearer();

        // Device binding: off, posting a bill is not stopped by it; on, it needs an active registered device.
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(12, false, false, false, 0, 0, "[]", 7, true)), b).andExpect(status().isOk()).andExpect(jsonPath("$.bindCounterDevices").value(true));
        call(post("/api/v1/sales/invoices").contentType(MediaType.APPLICATION_JSON).content("{}"), b).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SECURITY_DEVICE_REQUIRED"));
        call(post("/api/v1/sales/invoices").header("X-Meno-Device", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON).content("{}"), b).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SECURITY_DEVICE_REQUIRED"));
        call(post("/api/v1/sales/invoices").header("X-Meno-Device", "not-a-uuid").contentType(MediaType.APPLICATION_JSON).content("{}"), b).andExpect(status().isForbidden());
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        UUID device = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())", company, owner.tenantId());
            jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())", branch, owner.tenantId(), company);
            jdbc.update("insert into device (id, tenant_id, branch_id, name, status, created_at, updated_at) values (?, ?, ?, 'Counter 1', 'ACTIVE', now(), now())", device, owner.tenantId(), branch);
            return null;
        });
        Thread.sleep(16_000);
        call(post("/api/v1/sales/invoices").header("X-Meno-Device", device.toString()).contentType(MediaType.APPLICATION_JSON).content("{}"), b).andExpect(r -> assertThat(r.getResponse().getContentAsString()).doesNotContain("SECURITY_DEVICE_REQUIRED"));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update device set status = 'RETIRED' where id = ?", device));
        Thread.sleep(16_000);
        call(post("/api/v1/sales/invoices").header("X-Meno-Device", device.toString()).contentType(MediaType.APPLICATION_JSON).content("{}"), b).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SECURITY_DEVICE_REQUIRED"));

        // A PAN is sealed when saved; the owner sees it in full, others masked, and a masked value sent back keeps the stored one.
        UUID party = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at) values (?, ?, 'CUSTOMER', 'Ravi Medicals', true, ?, ?)", party, owner.tenantId(), now, now));
        String tax = call(get("/api/v1/parties/" + party + "/tax"), b).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long pv = ((Number) JsonPath.read(tax, "$.version")).longValue();
        call(put("/api/v1/parties/" + party + "/tax").header("If-Match", "\"" + pv + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"pan\":\"ABCDE1234F\",\"relatedParty\":false,\"tdsApplicable\":false}"), b).andExpect(status().isOk()).andExpect(jsonPath("$.pan").value("ABCDE1234F"));
        assertThat(TenantContext.callAsSystem(() -> jdbc.queryForObject("select pan is null and pan_ciphertext is not null and pan_last4 = '234F' and pan_key_id = 'k2' from party where id = ?", Boolean.class, party))).isTrue();
        String manager = bearer(staff(owner, "BRANCH_MANAGER"));
        call(get("/api/v1/parties/" + party + "/tax"), manager).andExpect(status().isOk()).andExpect(jsonPath("$.pan").value("XXXXXX234F"));
        call(get("/api/v1/parties/" + party + "/tax"), other.bearer()).andExpect(status().isNotFound());

        // Key rotation: a row under the retired key and one kept as plain text are both moved under the active key; the PAN reads the same after.
        UUID older = Uuids.v7();
        UUID plain = Uuids.v7();
        SensitiveFieldCipher oldCipher = new SensitiveFieldCipher(KEYRING, "k1");
        var sealed = oldCipher.seal(owner.tenantId(), older, "FGHIJ5678K");
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at, pan_ciphertext, pan_nonce, pan_wrapped_key, pan_key_id, pan_last4) values (?, ?, 'SUPPLIER', 'Old Key Pharma', true, ?, ?, ?, ?, ?, 'k1', '678K')",
                    older, owner.tenantId(), now, now, sealed.ciphertext(), sealed.nonce(), sealed.wrappedKey());
            jdbc.update("insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at, pan) values (?, ?, 'SUPPLIER', 'Plain Pharma', true, ?, ?, 'KLMNO9012P')", plain, owner.tenantId(), now, now);
            return null;
        });
        call(get(URL + "/data-protection"), b).andExpect(status().isOk()).andExpect(jsonPath("$.vaults[?(@.vault=='PARTY_PAN')].behind").value(org.hamcrest.Matchers.contains(2))).andExpect(jsonPath("$.vaults[?(@.vault=='PARTY_PAN')].activeKeyId").value(org.hamcrest.Matchers.contains("k2")))
                .andExpect(jsonPath("$.vaults[?(@.vault=='PAYMENT')].ready").value(org.hamcrest.Matchers.contains(true))).andExpect(jsonPath("$.vaults[?(@.vault=='COMPLIANCE')].ready").value(org.hamcrest.Matchers.contains(false)))
                .andExpect(jsonPath("$.due").value(true)).andExpect(jsonPath("$.canUnmask").value(true)).andExpect(jsonPath("$.canRotate").value(true));
        call(post(URL + "/data-protection/rotate"), manager).andExpect(status().isForbidden());
        call(post(URL + "/data-protection/rotate"), b).andExpect(status().isOk()).andExpect(jsonPath("$.rowsMoved").value(2)).andExpect(jsonPath("$.failed").value(0));
        assertThat(TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from party where tenant_id = ? and pan_key_id = 'k2' and pan is null", Long.class, owner.tenantId()))).isEqualTo(3L);
        call(get(URL + "/data-protection"), b).andExpect(jsonPath("$.vaults[?(@.vault=='PARTY_PAN')].behind").value(org.hamcrest.Matchers.contains(0))).andExpect(jsonPath("$.due").value(false)).andExpect(jsonPath("$.history.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.lastRotation").isNotEmpty());
        call(get("/api/v1/parties/" + party + "/tax"), b).andExpect(jsonPath("$.pan").value("ABCDE1234F"));
        call(post(URL + "/data-protection/rotate"), b).andExpect(jsonPath("$.rowsMoved").value(0));
        // Another business sees only its own rows.
        call(get(URL + "/data-protection"), other.bearer()).andExpect(jsonPath("$.vaults[?(@.vault=='PARTY_PAN')].behind").value(org.hamcrest.Matchers.contains(0))).andExpect(jsonPath("$.history.length()").value(0));
    }

    @Test
    void permissionsFollowThePolicyPermissions() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "secperm2", "sp-terms");
        String billing = bearer(staff(owner, "BILLING_OPERATOR"));
        String admin = bearer(staff(owner, "ADMIN"));
        call(get(URL), "Bearer none").andExpect(status().isUnauthorized());
        for (String path : new String[] { URL, URL + "/data-protection" }) {
            call(get(path), billing).andExpect(status().isForbidden());
            call(get(path), admin).andExpect(status().isOk());
        }
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(12, false, false, false, 0, 0, "[]", 7, false)), billing).andExpect(status().isForbidden());
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(12, false, false, false, 0, 0, "[]", 7, false)), admin).andExpect(status().isForbidden());
        call(post(URL + "/data-protection/rotate"), billing).andExpect(status().isForbidden());
        call(post(URL + "/data-protection/rotate"), admin).andExpect(status().isForbidden());
    }
}
