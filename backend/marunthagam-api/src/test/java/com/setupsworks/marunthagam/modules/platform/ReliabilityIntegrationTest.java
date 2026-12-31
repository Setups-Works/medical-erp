package com.setupsworks.marunthagam.modules.platform;

import static org.assertj.core.api.Assertions.assertThat;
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

import java.time.Instant;
import java.util.UUID;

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

/** Reliability (PLT-41, PLT-43, SEC-15) on PostgreSQL 17: the checks on real rows, settings, copies, drills, the recovery window, performance measurements and who may do what. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=rel-terms",
        "meno.rate-limit.enabled=false",
        "meno.platform.bootstrap.email=Rel@Platform.test",
        "meno.platform.bootstrap.full-name=Reliability Staff",
        "meno.platform.bootstrap.password=platform-pass-123",
        "meno.platform.webauthn.rp-id=staff.meno.test",
        "meno.platform.webauthn.origins=https://staff.meno.test"
})
@AutoConfigureMockMvc
class ReliabilityIntegrationTest {

    private static final String P = "/api/v1/platform/reliability";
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
        return login("rel@platform.test");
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


    private static String str(String json, String path) {
        Object o = first(json, path);
        return String.valueOf(o);
    }

    private String limited() throws Exception {
        String email = "limited@platform.test";
        TenantContext.runAsSystem(() -> new TransactionTemplate(tx).executeWithoutResult(s -> {
            if (users.findByEmail(email).isEmpty()) {
                users.save(new PlatformUser(email, encoder.encode(PASS), "Limited Staff", java.time.Instant.now()));
            }
        }));
        return login(email);
    }

    private String setting(String json, String code, String field) {
        return str(json, "$.settings[?(@.code=='" + code + "')]." + field);
    }

    private ResultActions change(String token, String code, String json) throws Exception {
        String ov = send(get(P), token, null).andReturn().getResponse().getContentAsString();
        String version = ov.contains("\"code\":\"" + code + "\"") ? setting(ov, code, "version") : "1";
        return send(put(P + "/settings/" + code).header("If-Match", "\"" + version + "\""), token, json);
    }

    @Test
    void aBusinessTokenAndASignedOutCallerGetNothing() throws Exception {
        SignedUp business = CrossTenantSupport.signUp(mvc, "rel", "rel-terms");
        send(get(P), business.bearer(), null).andExpect(status().is4xxClientError());
        send(get(P), null, null).andExpect(status().isUnauthorized());
        send(post(P + "/drills"), business.bearer(), "{}").andExpect(status().is4xxClientError());
        send(post(P + "/measurements"), business.bearer(), "{}").andExpect(status().is4xxClientError());
        String limited = limited();
        send(get(P), limited, null).andExpect(status().isForbidden());
        send(post(P + "/drills"), limited, "{\"id\":\"" + UUID.randomUUID() + "\",\"startedAt\":\"2026-01-01T00:00:00Z\",\"finishedAt\":\"2026-01-01T01:00:00Z\",\"passed\":true}").andExpect(status().isForbidden());
        send(put(P + "/settings/active_tier").header("If-Match", "\"1\""), limited, "{\"textValue\":\"STANDARD\"}").andExpect(status().isForbidden());
    }

    @Test
    void theChecksSayWhatIsNotYetTrueAndTurnGreenAsEvidenceIsRecorded() throws Exception {
        String a = staffA();
        String b = staffB();
        // Nothing recorded: the honest answer is not green.
        String first = send(get(P), a, null).andExpect(status().isOk()).andExpect(jsonPath("$.tiers.length()").value(3)).andExpect(jsonPath("$.tier.code").value("PILOT")).andExpect(jsonPath("$.budgets.length()").value(4))
                .andExpect(jsonPath("$.canManage").value(true)).andReturn().getResponse().getContentAsString();
        assertThat(str(first, "$.checks[?(@.code=='PITR')].status")).isEqualTo("WARN");
        assertThat(str(first, "$.checks[?(@.code=='DRILL')].status")).isEqualTo("WARN");
        assertThat(str(first, "$.checks[?(@.code=='BUDGETS')].status")).isEqualTo("UNKNOWN");
        // Settings: tier, region, range checks, optimistic lock.
        change(a, "active_tier", "{\"textValue\":\"NOPE\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("textValue"));
        change(a, "primary_region", "{\"textValue\":\"Central India\"}").andExpect(status().isBadRequest());
        change(a, "pitr_retention_days", "{\"intValue\":0}").andExpect(status().isBadRequest());
        change(a, "pitr_enabled", "{\"intValue\":2}").andExpect(status().isBadRequest());
        change(a, "nope_setting", "{\"intValue\":1}").andExpect(status().isNotFound());
        send(put(P + "/settings/primary_region").header("If-Match", "\"99\""), a, "{\"textValue\":\"centralindia\"}").andExpect(status().isConflict());
        change(a, "primary_region", "{\"textValue\":\"centralindia\"}").andExpect(status().isOk());
        change(a, "pitr_enabled", "{\"intValue\":1}").andExpect(status().isOk());
        change(a, "active_tier", "{\"textValue\":\"STANDARD\"}").andExpect(status().isOk());
        // The recovery window: behind by more than the tier's RPO fails, within it passes.
        Instant now = Instant.now();
        send(put(P + "/pitr"), a, "{\"earliestRestorePoint\":\"" + now.plusSeconds(3600) + "\",\"archiveLagMinutes\":3}").andExpect(status().isBadRequest());
        send(put(P + "/pitr"), a, "{\"earliestRestorePoint\":\"" + now.minusSeconds(8 * 86400) + "\",\"archiveLagMinutes\":40}").andExpect(status().isOk());
        assertThat(str(send(get(P), a, null).andReturn().getResponse().getContentAsString(), "$.checks[?(@.code=='PITR')].status")).isEqualTo("FAIL");
        send(put(P + "/pitr"), a, "{\"earliestRestorePoint\":\"" + now.minusSeconds(8 * 86400) + "\",\"archiveLagMinutes\":4}").andExpect(status().isOk());
        assertThat(str(send(get(P), a, null).andReturn().getResponse().getContentAsString(), "$.checks[?(@.code=='PITR')].status")).isEqualTo("OK");

        // A backup, its copy: not locked, shared credentials, no deletion protection => the ransomware checks fail.
        UUID run = UUID.randomUUID();
        TenantContext.runAsSystem(() -> jdbc.update("insert into backup_run (id, status, started_at, finished_at, size_bytes, uploaded) values (?, 'SUCCEEDED', now() - interval '2 hours', now() - interval '1 hour', 1000, true)", run));
        String overview = send(get(P), a, null).andReturn().getResponse().getContentAsString();
        assertThat(str(overview, "$.checks[?(@.code=='BACKUP')].status")).isEqualTo("OK");
        assertThat(str(overview, "$.checks[?(@.code=='COPY')].status")).isEqualTo("FAIL");
        UUID copy = UUID.randomUUID();
        String bad = "{\"id\":\"%s\",\"backupRunId\":\"%s\",\"region\":\"southindia\",\"encrypted\":%s,\"keyRef\":%s,\"immutableUntil\":%s,\"deletionProtected\":%s,\"separateCredentials\":%s}";
        send(post(P + "/copies"), a, bad.formatted(copy, run, true, "null", "null", false, false)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("keyRef"));
        send(post(P + "/copies"), a, bad.formatted(copy, UUID.randomUUID(), false, "null", "null", false, false)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("backupRunId"));
        send(post(P + "/copies"), a, bad.formatted(copy, run, false, "null", "null", false, false).replace("southindia", "Bad Region")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("region"));
        send(post(P + "/copies"), a, bad.formatted(copy, run, false, "null", "null", false, false)).andExpect(status().isCreated()).andExpect(jsonPath("$.region").value("southindia"));
        overview = send(get(P), a, null).andReturn().getResponse().getContentAsString();
        assertThat(str(overview, "$.checks[?(@.code=='COPY')].status")).isEqualTo("OK");
        for (String c : new String[] { "ENCRYPTED", "IMMUTABLE", "PROTECTED", "CREDENTIALS" }) {
            assertThat(str(overview, "$.checks[?(@.code=='" + c + "')].status")).as(c).isEqualTo("FAIL");
        }
        // Recording the same backup and region again replaces the copy; now everything is as it should be.
        String good = "{\"id\":\"%s\",\"backupRunId\":\"%s\",\"region\":\"southindia\",\"encrypted\":true,\"keyRef\":\"backup-key-2\",\"immutableUntil\":\"%s\",\"deletionProtected\":true,\"separateCredentials\":true}";
        send(post(P + "/copies"), a, good.formatted(UUID.randomUUID(), run, now.plusSeconds(30 * 86400))).andExpect(status().isCreated()).andExpect(jsonPath("$.keyRef").value("backup-key-2"));
        overview = send(get(P), a, null).andReturn().getResponse().getContentAsString();
        for (String c : new String[] { "COPY", "ENCRYPTED", "IMMUTABLE", "PROTECTED", "CREDENTIALS" }) {
            assertThat(str(overview, "$.checks[?(@.code=='" + c + "')].status")).as(c).isEqualTo("OK");
        }
        assertThat((int) JsonPath.read(overview, "$.backups[0].copies.length()")).isEqualTo(1);
        // A lock that ends too soon is only a warning.
        send(post(P + "/copies"), a, good.formatted(UUID.randomUUID(), run, now.plusSeconds(2 * 86400))).andExpect(status().isCreated());
        assertThat(str(send(get(P), a, null).andReturn().getResponse().getContentAsString(), "$.checks[?(@.code=='IMMUTABLE')].status")).isEqualTo("WARN");

        // Restore drills: timed against the tier's RTO (Standard: 120 minutes).
        UUID drill = UUID.randomUUID();
        String slow = "{\"id\":\"%s\",\"startedAt\":\"%s\",\"finishedAt\":\"%s\",\"passed\":true,\"note\":\"Restored into the scratch database\"}";
        send(post(P + "/drills"), a, slow.formatted(drill, now.minusSeconds(3 * 3600), now.plusSeconds(3600))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("finishedAt"));
        send(post(P + "/drills"), a, slow.formatted(drill, now.minusSeconds(60), now.minusSeconds(3600))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("finishedAt"));
        send(post(P + "/drills"), a, slow.formatted(drill, now.minusSeconds(5 * 3600), now.minusSeconds(60))).andExpect(status().isCreated()).andExpect(jsonPath("$.withinRto").value(false)).andExpect(jsonPath("$.rtoTargetMinutes").value(120));
        send(post(P + "/drills"), a, slow.formatted(drill, now.minusSeconds(5 * 3600), now.minusSeconds(60))).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(drill.toString()));
        assertThat(str(send(get(P), a, null).andReturn().getResponse().getContentAsString(), "$.checks[?(@.code=='DRILL')].status")).isEqualTo("FAIL");
        send(post(P + "/drills"), b, slow.formatted(UUID.randomUUID(), now.minusSeconds(3600), now.minusSeconds(30))).andExpect(status().isCreated()).andExpect(jsonPath("$.withinRto").value(true));
        overview = send(get(P), a, null).andReturn().getResponse().getContentAsString();
        assertThat(str(overview, "$.checks[?(@.code=='DRILL')].status")).isEqualTo("OK");
        assertThat((int) JsonPath.read(overview, "$.drills.length()")).isEqualTo(2);

        // Performance budgets: a broken one fails the check; a replay of an item is ignored.
        UUID m1 = UUID.randomUUID();
        String items = "{\"source\":\"CI\",\"buildRef\":\"abc1234\",\"items\":[{\"id\":\"%s\",\"code\":\"ITEM_SEARCH\",\"valueMs\":%s},{\"id\":\"%s\",\"code\":\"BILL_SAVE\",\"valueMs\":120.5}]}";
        send(post(P + "/measurements"), a, items.formatted(m1, "400", UUID.randomUUID())).andExpect(status().isCreated()).andExpect(jsonPath("$.saved").value(2));
        send(post(P + "/measurements"), a, items.formatted(m1, "400", UUID.randomUUID())).andExpect(status().isCreated()).andExpect(jsonPath("$.saved").value(1));
        send(post(P + "/measurements"), a, items.formatted(UUID.randomUUID(), "-1", UUID.randomUUID())).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("valueMs"));
        send(post(P + "/measurements"), a, items.formatted(UUID.randomUUID(), "1", UUID.randomUUID()).replace("\"CI\"", "\"BOT\"")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("source"));
        send(post(P + "/measurements"), a, items.formatted(UUID.randomUUID(), "1", UUID.randomUUID()).replace("ITEM_SEARCH", "NOPE")).andExpect(status().isBadRequest());
        overview = send(get(P), a, null).andReturn().getResponse().getContentAsString();
        assertThat(str(overview, "$.budgets[?(@.code=='ITEM_SEARCH')].passed")).isEqualTo("false");
        assertThat(str(overview, "$.checks[?(@.code=='BUDGETS')].status")).isEqualTo("FAIL");
        send(post(P + "/measurements"), a, items.formatted(UUID.randomUUID(), "90", UUID.randomUUID())).andExpect(status().isCreated());
        overview = send(get(P), a, null).andReturn().getResponse().getContentAsString();
        assertThat(str(overview, "$.budgets[?(@.code=='ITEM_SEARCH')].passed")).isEqualTo("true");
        assertThat(str(overview, "$.checks[?(@.code=='BUDGETS')].status")).isEqualTo("WARN");

        // Every change is in the staff change log.
        assertThat((Long) TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from platform_change where action in ('RELIABILITY_SETTING','BACKUP_COPY','RESTORE_DRILL','PITR_STATUS','PERF_MEASUREMENT')", Long.class))).isGreaterThanOrEqualTo(10L);
    }

    /** The numbers CI reads (contracts/performance/budgets.json) and the ones the page shows (perf_budget) are one set. */
    @Test
    void theBudgetFileAndTheDatabaseAgree() throws Exception {
        String file = java.nio.file.Files.readString(java.nio.file.Path.of("../../contracts/performance/budgets.json"));
        for (var row : TenantContext.<java.util.List<java.util.Map<String, Object>>>callAsSystem(() -> jdbc.queryForList("select code, threshold_ms, percentile from perf_budget"))) {
            String code = (String) row.get("code");
            int threshold = ((Number) row.get("threshold_ms")).intValue();
            assertThat(file).as(code).containsPattern("\"code\": \"" + code + "\".*\"thresholdMs\": " + threshold + ",");
        }
    }
}
