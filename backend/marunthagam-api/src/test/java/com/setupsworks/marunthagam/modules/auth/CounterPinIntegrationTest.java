package com.setupsworks.marunthagam.modules.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/** Counter PIN and fast user switch (PLT-10) on PostgreSQL 17. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=pin-terms",
        "meno.identity.pin.max-attempts=3",
        "meno.rate-limit.enabled=true",
        "meno.rate-limit.rules.signup.capacity=50",
        "meno.rate-limit.rules.login.capacity=200",
        "meno.rate-limit.rules.counter-pin-set.capacity=200",
        "meno.rate-limit.rules.counter-pin-remove.capacity=200",
        "meno.rate-limit.rules.switch-user.capacity=30"
})
@AutoConfigureMockMvc
class CounterPinIntegrationTest {

    private static final String PIN_URL = "/api/v1/me/counter-pin";
    private static final String SWITCH = "/api/v1/auth/switch-user";
    private static final String PEOPLE = "/api/v1/auth/switch-users";
    private static final String PASS = "tenant-pass-123";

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

    private record Staff(UUID id, String email) {
    }

    private record Session(String bearer, Cookie cookie) {
    }

    private Staff staff(SignedUp owner, String name) {
        String email = UUID.randomUUID() + "@staff.test";
        AppUser user = TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode(PASS), name, Set.of("BILLING_OPERATOR"), Instant.now())));
        return new Staff(user.getId(), email);
    }

    private Session login(String email) throws Exception {
        var response = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"%s\"}".formatted(email, PASS)))
                .andExpect(status().isOk()).andReturn().getResponse();
        return new Session("Bearer " + JsonPath.read(response.getContentAsString(), "$.accessToken"), response.getCookie("meno_refresh"));
    }

    private ResultActions setPin(String bearer, String password, String pin) throws Exception {
        return mvc.perform(put(PIN_URL).header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"%s\",\"pin\":\"%s\"}".formatted(password, pin)));
    }

    private ResultActions switchTo(Session from, String device, UUID userId, String pin) throws Exception {
        var request = post(SWITCH).header("Authorization", from.bearer()).contentType(MediaType.APPLICATION_JSON).content("{\"userId\":\"%s\",\"pin\":\"%s\"}".formatted(userId, pin));
        if (device != null) {
            request.header("X-Meno-Device", device);
        }
        if (from.cookie() != null) {
            request.cookie(from.cookie());
        }
        return mvc.perform(request);
    }

    private String device(SignedUp owner, String name) throws Exception {
        UUID branch = CrossTenantSupport.mainBranch(jdbc, owner);
        String json = mvc.perform(post("/api/v1/sync/devices").header("Authorization", owner.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"branchId\":\"%s\",\"name\":\"%s\"}".formatted(branch, name))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.id");
    }

    private void sql(SignedUp who, String statement, Object... args) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(statement, args));
    }

    @Test
    void aPinIsSetUsedToSwitchUserAndRefusedWhereItShouldBe() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pin", "pin-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "pin2", "pin-terms");
        Staff asha = staff(owner, "Asha Billing");
        String device = device(owner, "Front counter");
        String otherDevice = device(other, "Other counter");

        // ---- my own PIN
        mvc.perform(get(PIN_URL)).andExpect(status().isUnauthorized());
        String ashaBearer = login(asha.email()).bearer();
        mvc.perform(get(PIN_URL).header("Authorization", ashaBearer)).andExpect(status().isOk()).andExpect(jsonPath("$.set").value(false)).andExpect(jsonPath("$.allowed").value(true))
                .andExpect(jsonPath("$.minLength").value(4)).andExpect(jsonPath("$.maxLength").value(6)).andExpect(jsonPath("$.maxAttempts").value(3)).andExpect(jsonPath("$.lockMinutes").value(15));
        setPin(ashaBearer, "not-my-password", "4821").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IDENTITY_PASSWORD_WRONG"));
        setPin(ashaBearer, PASS, "123").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IDENTITY_PIN_INVALID")).andExpect(jsonPath("$.field").value("pin"));
        setPin(ashaBearer, PASS, "1234567").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IDENTITY_PIN_INVALID"));
        setPin(ashaBearer, PASS, "12a4").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        setPin(ashaBearer, PASS, "4821").andExpect(status().isOk()).andExpect(jsonPath("$.set").value(true));
        setPin(ashaBearer, PASS, "730915").andExpect(status().isOk());
        String hash = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject("select pin_hash from user_pin where user_id = ?", String.class, asha.id()));
        assertThat(hash).doesNotContain("730915");

        // ---- switching: only on a registered device of this business
        Session ownerSession = login(owner.email());
        mvc.perform(get(PEOPLE).header("Authorization", ownerSession.bearer())).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AUTH_COUNTER_DEVICE_REQUIRED"));
        mvc.perform(get(PEOPLE).header("Authorization", ownerSession.bearer()).header("X-Meno-Device", device)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].fullName").value("Asha Billing"));
        switchTo(ownerSession, null, asha.id(), "730915").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AUTH_COUNTER_DEVICE_REQUIRED"));
        switchTo(ownerSession, otherDevice, asha.id(), "730915").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AUTH_COUNTER_DEVICE_REQUIRED"));
        switchTo(ownerSession, "not-a-uuid", asha.id(), "730915").andExpect(status().isForbidden());
        switchTo(new Session("Bearer nonsense", null), device, asha.id(), "730915").andExpect(status().isUnauthorized());

        // ---- another business learns nothing: the same answer as for nobody
        Session otherSession = login(other.email());
        String foreign = switchTo(otherSession, otherDevice, asha.id(), "730915").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AUTH_PIN_INVALID")).andReturn().getResponse().getContentAsString();
        String nobody = switchTo(otherSession, otherDevice, UUID.randomUUID(), "730915").andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(foreign, "$.detail")).isEqualTo(JsonPath.read(nobody, "$.detail"));
        mvc.perform(get(PEOPLE).header("Authorization", otherSession.bearer()).header("X-Meno-Device", otherDevice)).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));

        // ---- the switch signs in like sign-in and ends the computer's earlier session
        var switched = switchTo(ownerSession, device, asha.id(), "730915").andExpect(status().isOk()).andExpect(jsonPath("$.user.id").value(asha.id().toString())).andReturn().getResponse();
        Cookie ashaCookie = switched.getCookie("meno_refresh");
        String switchedBearer = "Bearer " + JsonPath.read(switched.getContentAsString(), "$.accessToken");
        mvc.perform(get("/api/v1/auth/me").header("Authorization", switchedBearer)).andExpect(jsonPath("$.userId").value(asha.id().toString()));
        mvc.perform(post("/api/v1/auth/refresh").cookie(ownerSession.cookie())).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/refresh").cookie(ashaCookie)).andExpect(status().isOk()).andExpect(jsonPath("$.user.id").value(asha.id().toString()));
        Integer audited = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where tenant_id = ? and summary like 'Asha Billing signed in with the counter PIN%'", Integer.class, owner.tenantId()));
        assertThat(audited).isEqualTo(1);

        // ---- a person with a passkey, or whose role must have one, is refused
        Session s = login(owner.email());
        sql(owner, "insert into user_passkey (id, tenant_id, user_id, credential_id, public_key, label, created_at) values (?, ?, ?, ?, ?, 'key', now())",
                UUID.randomUUID(), owner.tenantId(), asha.id(), new byte[] { 1, 2, 3 }, new byte[] { 4 });
        switchTo(s, device, asha.id(), "730915").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AUTH_PIN_NOT_ALLOWED"));
        setPin(switchedBearer, PASS, "4821").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IDENTITY_PIN_NOT_ALLOWED"));
        mvc.perform(get(PEOPLE).header("Authorization", s.bearer()).header("X-Meno-Device", device)).andExpect(jsonPath("$.items.length()").value(0));
        sql(owner, "delete from user_passkey where user_id = ?", asha.id());

        // ---- wrong PINs lock the PIN, not the password
        switchTo(s, device, asha.id(), "0000").andExpect(status().isBadRequest());
        switchTo(s, device, asha.id(), "0000").andExpect(status().isBadRequest());
        switchTo(s, device, asha.id(), "0000").andExpect(status().isLocked()).andExpect(jsonPath("$.code").value("AUTH_PIN_LOCKED"));
        switchTo(s, device, asha.id(), "730915").andExpect(status().isLocked());
        login(asha.email());
        setPin(login(asha.email()).bearer(), PASS, "5173").andExpect(status().isOk());
        switchTo(s, device, asha.id(), "5173").andExpect(status().isOk());

        // ---- a disabled person is refused; a password reset removes the PIN
        s = login(owner.email());
        sql(owner, "update app_user set status = 'DISABLED' where id = ?", asha.id());
        switchTo(s, device, asha.id(), "5173").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AUTH_ACCOUNT_DISABLED"));
        sql(owner, "update app_user set status = 'ACTIVE' where id = ?", asha.id());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            passwords.changePassword(asha.id(), PASS);
            return null;
        });
        switchTo(s, device, asha.id(), "5173").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AUTH_PIN_INVALID"));

        // ---- deactivating removes it too; removing needs the password
        setPin(login(asha.email()).bearer(), PASS, "5173").andExpect(status().isOk());
        String asha2 = login(asha.email()).bearer();
        mvc.perform(post(PIN_URL + "/remove").header("Authorization", asha2).contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"wrong-password\"}")).andExpect(status().isBadRequest());
        mvc.perform(post(PIN_URL + "/remove").header("Authorization", asha2).contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"%s\"}".formatted(PASS)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.set").value(false));
        setPin(asha2, PASS, "5173").andExpect(status().isOk());
        mvc.perform(post("/api/v1/admin/users/{id}/deactivate", asha.id()).header("Authorization", s.bearer())).andExpect(status().isOk());
        assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject("select count(*) from user_pin where user_id = ?", Integer.class, asha.id()))).isZero();

        // ---- a retired device can't switch, and guessing is rate limited
        sql(owner, "update device set status = 'RETIRED' where id = ?::uuid", device);
        switchTo(s, device, asha.id(), "5173").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AUTH_COUNTER_DEVICE_REQUIRED"));
        int limited = 200;
        for (int i = 0; i < 31 && limited != 429; i++) {
            limited = switchTo(s, device, asha.id(), "5173").andReturn().getResponse().getStatus();
        }
        assertThat(limited).isEqualTo(429);
    }
}
