package com.setupsworks.marunthagam.modules.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.subscription.domain.LicenseKeyCodec;
import com.setupsworks.marunthagam.modules.subscription.domain.LicenseKeyHasher;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseAttemptStore;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseStore;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseStore.NewLicense;
import com.setupsworks.marunthagam.modules.subscription.repository.PlanStore;
import com.setupsworks.marunthagam.modules.subscription.repository.PlanStore.PlanRow;
import com.setupsworks.marunthagam.modules.subscription.repository.SubscriptionStore;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * License activation (LIC-03) on PostgreSQL 17: the key is bound to the business in the token, every key problem gets
 * the same answer, 5 tries in 15 minutes, every attempt is recorded (and kept when the person gets an error), two
 * simultaneous activations of one key have one winner, and no key ever reaches the audit trail, the attempt log or the
 * log. Keys here are made up for the tests. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=lic-terms",
        "meno.rate-limit.enabled=false",
        // 32 bytes of 0x2a, base64: a test pepper, not a real one.
        "meno.subscription.license.key-pepper=KioqKioqKioqKioqKioqKioqKioqKioqKioqKioqKio="
})
@AutoConfigureMockMvc
class LicenseActivationIntegrationTest {

    private static final String BASE = "/api/v1/license";
    private static final SecureRandom RANDOM = new SecureRandom();

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PlanStore plans;
    @Autowired
    LicenseStore licenses;
    @Autowired
    LicenseAttemptStore attempts;
    @Autowired
    SubscriptionStore subscriptions;
    @Autowired
    LicenseKeyHasher hasher;
    @Autowired
    AppUserRepository users;
    @Autowired
    PasswordEncoder passwordEncoder;
    @Autowired
    java.time.Clock clock;

    /** The business day the server uses (UTC clock), not the machine's zone. */
    private LocalDate today() {
        return LocalDate.now(clock);
    }

    // ------------------------------------------------------------------ happy path

    @Test
    void ownerActivatesAKeyAndTheBusinessGetsItsPlan(CapturedOutput output) throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "licok", "lic-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "licother", "lic-terms");
        UUID plan = plan("LIC_OK_" + shortId(), "RETAIL", 3, 2);
        String key = issue(plan, "RETAIL", 3, 2, today().minusDays(1), today().plusDays(364));

        call(get(BASE), owner.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$.activated").value(false))
                .andExpect(jsonPath("$.plan").doesNotExist());

        // The body may carry other fields (a tenant id, say); the business always comes from the token.
        String ok = call(post(BASE + "/activate"), owner.bearer(),
                "{\"licenseKey\":\"" + lower(LicenseKeyCodec.format(key)) + "\",\"tenantId\":\"" + other.tenantId() + "\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.activated").value(true))
                .andExpect(jsonPath("$.plan.edition").value("RETAIL")).andExpect(jsonPath("$.keyLast4").value(LicenseKeyCodec.last4(key)))
                .andExpect(jsonPath("$.limits.maxUsers").value(3)).andExpect(jsonPath("$.limits.maxBranches").value(2))
                .andExpect(jsonPath("$.limits.maxDevices").doesNotExist())
                .andExpect(jsonPath("$.validUntil").value(today().plusDays(364).toString()))
                .andExpect(jsonPath("$.licenseStatus").value("ACTIVE"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().exists("ETag"))
                .andReturn().getResponse().getContentAsString();
        assertThat(ok).doesNotContain(key).doesNotContain(LicenseKeyCodec.format(key));

        call(get(BASE), owner.bearer(), null).andExpect(jsonPath("$.activated").value(true))
                .andExpect(jsonPath("$.plan.code").value((String) JsonPath.read(ok, "$.plan.code")));
        call(get(BASE), other.bearer(), null).andExpect(jsonPath("$.activated").value(false));

        asSystem(() -> {
            Map<String, Object> row = jdbc.queryForMap("select status, tenant_id, activated_by from license where key_last4 = ? and plan_id = ?",
                    LicenseKeyCodec.last4(key), plan);
            assertThat(row.get("status")).isEqualTo("ACTIVE");
            assertThat(row.get("tenant_id")).isEqualTo(owner.tenantId());
            assertThat(row.get("activated_by")).isEqualTo(owner.userId());
            assertThat(subscriptions.find(owner.tenantId())).get().satisfies(s -> {
                assertThat(s.planId()).isEqualTo(plan);
                assertThat(s.maxUsers()).isEqualTo(3);
                assertThat(s.startsOn()).isEqualTo(today().minusDays(1));
            });
            assertThat(subscriptions.find(other.tenantId())).isEmpty();
            // The attempt: success, fingerprint of the keyed hash only, source address kept.
            Map<String, Object> attempt = jdbc.queryForMap("select * from license_activation_attempt where tenant_id = ?", owner.tenantId());
            assertThat(attempt.get("outcome")).isEqualTo("SUCCESS");
            assertThat(attempt.get("key_fingerprint")).isEqualTo(LicenseKeyHasher.fingerprint(hasher.hash(key)));
            assertThat(attempt.get("license_id")).isNotNull();
            assertThat(attempt.get("source_ip")).isNotNull();
            return null;
        });
        // Audited, with the last four characters only.
        String audit = asSystem(() -> jdbc.queryForList("select * from audit_log where tenant_id = ?", owner.tenantId()).toString());
        assertThat(audit).contains("ACTIVATE").contains("ending " + LicenseKeyCodec.last4(key));
        assertNoKeyAnywhere(key, owner, output);
    }

    @Test
    void activationReplacesAPlanMENOStaffSetAndTheSecondKeyIsRefused() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "licrep", "lic-terms");
        UUID staffPlan = plan("LIC_STAFF_" + shortId(), "BOTH", null, null);
        UUID plan = plan("LIC_REP_" + shortId(), "WHOLESALE", 10, 5);
        asSystem(() -> {
            subscriptions.insert(new SubscriptionStore.Row(UUID.randomUUID(), owner.tenantId(), staffPlan, "STAFF", "Staff plan", "BOTH",
                    null, null, null, null, List.of(), 0, true, today(), today().plusDays(10), -1), owner.userId(), Instant.now());
            return null;
        });
        String first = issue(plan, "WHOLESALE", 10, 5, today(), today().plusDays(100));
        String second = issue(plan, "WHOLESALE", 10, 5, today(), today().plusDays(100));
        call(post(BASE + "/activate"), owner.bearer(), key(first)).andExpect(status().isOk())
                .andExpect(jsonPath("$.plan.edition").value("WHOLESALE")).andExpect(jsonPath("$.trial").value(false));
        assertThat(asSystem(() -> subscriptions.find(owner.tenantId()).orElseThrow().version())).isEqualTo(1L);

        // One live license per business (renewal is LIC-10): the second key, and the same key again, answer the same way.
        for (String k : List.of(second, first)) {
            call(post(BASE + "/activate"), owner.bearer(), key(k)).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("SUBSCRIPTION_LICENSE_ALREADY_ACTIVE"));
        }
        assertThat(asSystem(() -> jdbc.queryForObject("select status from license where key_last4 = ? and plan_id = ? and tenant_id is null",
                String.class, LicenseKeyCodec.last4(second), plan))).isEqualTo("ISSUED");
    }

    // ------------------------------------------------------------------ one answer for every key problem

    @Test
    void everyKeyProblemGetsTheSameAnswerAndTheLogSaysWhy() throws Exception {
        UUID plan = plan("LIC_SAME_" + shortId(), "RETAIL", 1, 1);
        LocalDate today = today();
        String used = issue(plan, "RETAIL", 1, 1, today, today.plusDays(30));
        String revoked = issue(plan, "RETAIL", 1, 1, today, today.plusDays(30));
        String expired = issue(plan, "RETAIL", 1, 1, today.minusDays(60), today.minusDays(1));
        String unknown = LicenseKeyCodec.generate(RANDOM);
        asSystem(() -> jdbc.update("update license set status = 'REVOKED' where key_hash = ?", hasher.hash(revoked)));
        SignedUp holder = CrossTenantSupport.signUp(mvc, "licholder", "lic-terms");
        call(post(BASE + "/activate"), holder.bearer(), key(used)).andExpect(status().isOk());

        SignedUp a = CrossTenantSupport.signUp(mvc, "licsame", "lic-terms");
        String wrongCheck = LicenseKeyCodec.format(unknown).substring(0, 27) + (unknown.endsWith("0") ? "1" : "0");
        List<String> inputs = List.of(LicenseKeyCodec.format(unknown), LicenseKeyCodec.format(used), LicenseKeyCodec.format(revoked));
        String reference = null;
        for (String in : inputs) {
            String body = call(post(BASE + "/activate"), a.bearer(), "{\"licenseKey\":\"" + in + "\"}")
                    .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SUBSCRIPTION_LICENSE_INVALID"))
                    .andReturn().getResponse().getContentAsString();
            reference = reference == null ? body : reference;
            assertThat(body).isEqualTo(reference);
        }
        SignedUp b = CrossTenantSupport.signUp(mvc, "licsame2", "lic-terms");
        for (String in : List.of(LicenseKeyCodec.format(expired), wrongCheck, "MENO-NOT-A-KEY")) {
            String body = call(post(BASE + "/activate"), b.bearer(), "{\"licenseKey\":\"" + in + "\"}")
                    .andExpect(status().isUnprocessableEntity()).andReturn().getResponse().getContentAsString();
            assertThat(body).isEqualTo(reference);
        }
        // Nothing was activated for either business, and the reasons are in the log only.
        assertThat(asSystem(() -> jdbc.queryForList("select outcome from license_activation_attempt where tenant_id = ? order by at", String.class, a.tenantId())))
                .containsExactly("UNKNOWN", "ALREADY_USED", "REVOKED");
        assertThat(asSystem(() -> jdbc.queryForList("select outcome from license_activation_attempt where tenant_id = ? order by at", String.class, b.tenantId())))
                .containsExactly("EXPIRED", "MALFORMED", "MALFORMED");
        call(get(BASE), a.bearer(), null).andExpect(jsonPath("$.activated").value(false));
    }

    // ------------------------------------------------------------------ rate limit

    @Test
    void sixthAttemptInTheWindowIsRefusedWithoutLookingAtTheKeyAndTheWindowExpires() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "licrate", "lic-terms");
        UUID plan = plan("LIC_RATE_" + shortId(), "RETAIL", 1, 1);
        String good = issue(plan, "RETAIL", 1, 1, today(), today().plusDays(30));
        for (int i = 0; i < 5; i++) {
            call(post(BASE + "/activate"), owner.bearer(), key(LicenseKeyCodec.generate(RANDOM))).andExpect(status().isUnprocessableEntity());
        }
        // Even a good key is not looked at now; it stays unused.
        MvcResult limited = call(post(BASE + "/activate"), owner.bearer(), key(good)).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_LICENSE_RATE_LIMITED"))
                .andExpect(jsonPath("$.retryAfterSeconds").isNumber()).andReturn();
        long retry = Long.parseLong(limited.getResponse().getHeader("Retry-After"));
        assertThat(retry).isBetween(1L, 15L * 60);
        assertThat(limited.getResponse().getContentAsString()).doesNotContain("INVALID");
        call(post(BASE + "/activate"), owner.bearer(), key(good)).andExpect(status().isTooManyRequests());
        assertThat(asSystem(() -> jdbc.queryForObject("select status from license where key_hash = ?", String.class, hasher.hash(good)))).isEqualTo("ISSUED");
        // Every attempt is kept, the refused ones too, and the refusals did not extend the lock-out.
        assertThat(asSystem(() -> jdbc.queryForList("select outcome from license_activation_attempt where tenant_id = ? order by at", String.class, owner.tenantId())))
                .containsExactly("UNKNOWN", "UNKNOWN", "UNKNOWN", "UNKNOWN", "UNKNOWN", "RATE_LIMITED", "RATE_LIMITED");
    }

    @Test
    void attemptsOlderThanTheWindowDoNotCountAndOtherBusinessesAreNotAffected() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "licwin", "lic-terms");
        SignedUp neighbour = CrossTenantSupport.signUp(mvc, "licwin2", "lic-terms");
        UUID plan = plan("LIC_WIN_" + shortId(), "RETAIL", 1, 1);
        String good = issue(plan, "RETAIL", 1, 1, today(), today().plusDays(30));
        asSystem(() -> {
            for (int i = 0; i < 5; i++) {
                attempts.insert(UUID.randomUUID(), owner.tenantId(), owner.userId(), Instant.now().minus(20, ChronoUnit.MINUTES), "UNKNOWN", null, null, null);
            }
            return null;
        });
        // Five attempts 20 minutes ago are outside the 15-minute window.
        call(post(BASE + "/activate"), owner.bearer(), key(good)).andExpect(status().isOk());

        asSystem(() -> {
            for (int i = 0; i < 5; i++) {
                attempts.insert(UUID.randomUUID(), neighbour.tenantId(), neighbour.userId(), Instant.now().minus(2, ChronoUnit.MINUTES), "UNKNOWN", null, null, null);
            }
            return null;
        });
        String body = call(post(BASE + "/activate"), neighbour.bearer(), key(LicenseKeyCodec.generate(RANDOM)))
                .andExpect(status().isTooManyRequests()).andReturn().getResponse().getContentAsString();
        // The oldest of the five (2 minutes ago) leaves the window in about 13 minutes.
        assertThat((Integer) JsonPath.read(body, "$.retryAfterSeconds")).isBetween(12 * 60, 13 * 60 + 5);
    }

    @Test
    void attemptsAreInsertOnly() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "licappend", "lic-terms");
        call(post(BASE + "/activate"), owner.bearer(), key(LicenseKeyCodec.generate(RANDOM))).andExpect(status().isUnprocessableEntity());
        for (String sql : List.of("update license_activation_attempt set outcome = 'SUCCESS'", "delete from license_activation_attempt")) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> asSystem(() -> jdbc.update(sql))).hasMessageContaining("insert-only");
        }
        // The app's database role cannot empty the table either (no TRUNCATE right, and a trigger refuses it anyway).
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> asSystem(() -> jdbc.update("truncate license_activation_attempt"))).isNotNull();
    }

    // ------------------------------------------------------------------ race

    @Test
    void twoSimultaneousActivationsOfOneKeyHaveExactlyOneWinner() throws Exception {
        UUID plan = plan("LIC_RACE_" + shortId(), "RETAIL", 1, 1);
        String key = issue(plan, "RETAIL", 1, 1, today(), today().plusDays(30));
        SignedUp a = CrossTenantSupport.signUp(mvc, "licracea", "lic-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "licraceb", "lic-terms");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch go = new CountDownLatch(1);
            List<Callable<Integer>> work = List.of(() -> raced(go, a, key), () -> raced(go, b, key));
            List<Future<Integer>> futures = work.stream().map(pool::submit).toList();
            go.countDown();
            List<Integer> statuses = List.of(futures.get(0).get(), futures.get(1).get());
            assertThat(statuses).containsExactlyInAnyOrder(200, 422);
        } finally {
            pool.shutdownNow();
        }
        assertThat(asSystem(() -> jdbc.queryForObject("select count(*) from license where key_hash = ? and status = 'ACTIVE'", Long.class, hasher.hash(key)))).isEqualTo(1L);
        assertThat(asSystem(() -> jdbc.queryForObject("select count(*) from tenant_subscription where tenant_id in (?, ?)", Long.class, a.tenantId(), b.tenantId()))).isEqualTo(1L);
    }

    private int raced(CountDownLatch go, SignedUp who, String key) throws Exception {
        go.await();
        return call(post(BASE + "/activate"), who.bearer(), key(key)).andReturn().getResponse().getStatus();
    }

    // ------------------------------------------------------------------ access

    @Test
    void onlyTheOwnerMayActivateOrSeeTheLicenseAndInputIsChecked() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "licperm", "lic-terms");
        UUID plan = plan("LIC_PERM_" + shortId(), "RETAIL", 1, 1);
        String good = issue(plan, "RETAIL", 1, 1, today(), today().plusDays(30));
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR", "INVENTORY_MANAGER", "ACCOUNTANT" }) {
            String bearer = staffBearer(owner, role);
            call(post(BASE + "/activate"), bearer, key(good)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            call(get(BASE), bearer, null).andExpect(status().isForbidden());
        }
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE + "/activate").contentType(MediaType.APPLICATION_JSON).content(key(good))).andExpect(status().isUnauthorized());
        // Refused before any key was looked at: the key is untouched and nothing was recorded.
        assertThat(asSystem(() -> jdbc.queryForObject("select count(*) from license_activation_attempt where tenant_id = ?", Long.class, owner.tenantId()))).isZero();
        call(post(BASE + "/activate"), owner.bearer(), "{\"licenseKey\":\"  \"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        call(post(BASE + "/activate"), owner.bearer(), "{}").andExpect(status().isBadRequest());
        // Permissions are granted to the owner only (rule 13: checked by permission, not role name).
        List<String> granted = jdbc.queryForList("select role from role_permission where permission_code = 'subscription.license.activate'", String.class);
        assertThat(granted).containsExactly("OWNER");
        assertThat(jdbc.queryForList("select role from role_permission where permission_code = 'subscription.license.view'", String.class)).containsExactly("OWNER");
    }

    @Test
    void aBusinessSeesOnlyItsOwnLicenseRows() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "licxa", "lic-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "licxb", "lic-terms");
        UUID plan = plan("LIC_X_" + shortId(), "RETAIL", 1, 1);
        String forA = issue(plan, "RETAIL", 1, 1, today(), today().plusDays(30));
        call(post(BASE + "/activate"), a.bearer(), key(forA)).andExpect(status().isOk());
        call(get(BASE), b.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$.activated").value(false))
                .andExpect(jsonPath("$.keyLast4").doesNotExist());
        // Row level security: B's own session sees neither A's license nor A's attempts, nor the unused keys.
        TenantContext.callAs(b.tenantId(), b.userId(), () -> {
            assertThat(jdbc.queryForObject("select count(*) from license", Long.class)).isZero();
            assertThat(jdbc.queryForObject("select count(*) from license_activation_attempt", Long.class)).isZero();
            return null;
        });
        TenantContext.callAs(a.tenantId(), a.userId(), () -> {
            assertThat(jdbc.queryForObject("select count(*) from license", Long.class)).isEqualTo(1L);
            assertThat(jdbc.queryForObject("select count(*) from license_activation_attempt", Long.class)).isEqualTo(1L);
            return null;
        });
        // A business cannot write a license or its subscription itself.
        assertThat(TenantContext.callAs(b.tenantId(), b.userId(),
                () -> jdbc.update("update license set tenant_id = ? where tenant_id = ?", b.tenantId(), a.tenantId()))).isZero();
        assertThat(TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("update tenant_subscription set max_users = 99"))).isZero();
        assertThat(TenantContext.callAs(b.tenantId(), b.userId(), () -> jdbc.update("update license set status = 'REVOKED'"))).isZero();
    }

    // ------------------------------------------------------------------ helpers

    private void assertNoKeyAnywhere(String key, SignedUp owner, CapturedOutput output) {
        String formatted = LicenseKeyCodec.format(key);
        String attemptsText = asSystem(() -> jdbc.queryForList("select * from license_activation_attempt").toString());
        String auditText = asSystem(() -> jdbc.queryForList("select * from audit_log where tenant_id = ?", owner.tenantId()).toString());
        for (String text : List.of(attemptsText, auditText, output.getAll())) {
            assertThat(text).doesNotContain(key).doesNotContain(formatted).doesNotContain(key.substring(4));
        }
    }

    private UUID plan(String code, String edition, Integer users, Integer branches) {
        UUID id = UUID.randomUUID();
        asSystem(() -> {
            plans.insert(new PlanRow(id, code, "Plan " + code, edition, users, branches, null, null, List.of("OFFLINE_BILLING"), 12, 15,
                    new BigDecimal("1000"), "INR", true, LocalDate.of(2020, 1, 1), null, 0), null, Instant.now());
            return null;
        });
        return id;
    }

    /** Issues a made-up key as LIC-02 will: hash with the configured pepper, keep only the last four. Returns the canonical key. */
    private String issue(UUID plan, String edition, Integer users, Integer branches, LocalDate from, LocalDate to) {
        String key = LicenseKeyCodec.generate(RANDOM);
        asSystem(() -> {
            licenses.insert(new NewLicense(UUID.randomUUID(), hasher.hash(key), LicenseKeyCodec.last4(key), plan, "Test buyer", edition,
                    users, branches, null, null, List.of("OFFLINE_BILLING"), 15, false, from, to), null, Instant.now());
            return null;
        });
        return key;
    }

    private static String key(String canonical) {
        return "{\"licenseKey\":\"" + LicenseKeyCodec.format(canonical) + "\"}";
    }

    private static String lower(String s) {
        return s.toLowerCase(java.util.Locale.ROOT).replace("-", " ");
    }

    private static String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(java.util.Locale.ROOT);
    }

    private static <T> T asSystem(java.util.function.Supplier<T> work) {
        return TenantContext.callAsSystem(work);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer, String json) throws Exception {
        if (json != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(req.header("Authorization", bearer));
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
