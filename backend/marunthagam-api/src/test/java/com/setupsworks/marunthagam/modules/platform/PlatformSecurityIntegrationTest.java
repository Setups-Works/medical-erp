package com.setupsworks.marunthagam.modules.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.platform.service.SecurityMonitoringService;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * /platform/security (PLT-44, SEC-07) on PostgreSQL 17: findings with patch deadlines, incidents with the CERT-In
 * clock, ASVS release reviews, certifications, controls, retention limits, and the detection rules turning
 * failed sign-ins, realm-crossing tokens and audit rows into alerts. Staff only; a business token is refused.
 * Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=security-terms",
        "meno.rate-limit.enabled=false",
        "meno.security.detection.enabled=false",
        "meno.platform.bootstrap.email=Admin@Platform.test",
        "meno.platform.bootstrap.full-name=Test Admin",
        "meno.platform.bootstrap.password=platform-pass-123"
})
@AutoConfigureMockMvc
class PlatformSecurityIntegrationTest {

    private static final String BASE = "/api/v1/platform/security";

    @Autowired
    MockMvc mvc;

    @Autowired
    AdminSql admin;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    SecurityMonitoringService monitoring;

    @Test
    void findingsGetTheirDeadlineFromTheSeverityAndFollowTheRules() throws Exception {
        String staff = login("admin@platform.test", "platform-pass-123");
        get(staff, BASE + "/options").andExpect(status().isOk())
                .andExpect(jsonPath("$.severities[0].code").value("CRITICAL"))
                .andExpect(jsonPath("$.severities[0].patchDays").value(7))
                .andExpect(jsonPath("$.chapters.length()").value(14));

        post(staff, BASE + "/findings", finding("VAPT", "HIGH", "x", "2026-12-01")).andExpect(status().isBadRequest());
        post(staff, BASE + "/findings", finding("NOPE", "HIGH", "Reflected XSS in search", "2026-12-01"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SECURITY_SOURCE_UNKNOWN"));
        post(staff, BASE + "/findings", finding("VAPT", "SEVERE", "Reflected XSS in search", "2026-12-01"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SECURITY_SEVERITY_UNKNOWN"));
        post(staff, BASE + "/findings", finding("VAPT", "HIGH", "Reflected XSS in search", "2999-01-01"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SECURITY_DATE_FUTURE"));

        String json = post(staff, BASE + "/findings", finding("VAPT", "CRITICAL", "Auth bypass " + suffix(), "2026-12-01"))
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.dueOn").value("2026-12-08")).andExpect(jsonPath("$.overdue").value(true))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$.id");

        put(staff, BASE + "/findings/" + id, update("HIGH", "Auth bypass", "IN_PROGRESS", "fix on branch"), null)
                .andExpect(status().isPreconditionRequired());
        put(staff, BASE + "/findings/" + id, update("HIGH", "Auth bypass", "IN_PROGRESS", "fix on branch"), "\"9\"")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        put(staff, BASE + "/findings/" + id, update("HIGH", "Auth bypass", "IN_PROGRESS", "fix on branch"), "\"1\"")
                .andExpect(status().isOk()).andExpect(jsonPath("$.dueOn").value("2026-12-31"))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        put(staff, BASE + "/findings/" + id, update("HIGH", "Auth bypass", "ACCEPTED_RISK", ""), "\"2\"")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SECURITY_RISK_REASON_REQUIRED"));
        put(staff, BASE + "/findings/" + id, update("HIGH", "Auth bypass", "FIXED", "patched in 1.4.1"), "\"2\"")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("FIXED"))
                .andExpect(jsonPath("$.resolvedOn").isNotEmpty()).andExpect(jsonPath("$.overdue").value(false));
        put(staff, BASE + "/findings/" + UUID.randomUUID(), update("HIGH", "Auth bypass", "FIXED", "x"), "\"1\"")
                .andExpect(status().isNotFound());

        get(staff, BASE + "/findings?status=FIXED&source=VAPT&q=auth").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id=='" + id + "')]").isNotEmpty());
        get(staff, "/api/v1/platform/releases/changes").andExpect(jsonPath("$.items[0].action").value("SECURITY_FINDING_UPDATE"));
    }

    @Test
    void incidentsCarryTheCertInClockAndCannotBeResolvedBeforeTheReport() throws Exception {
        String staff = login("admin@platform.test", "platform-pass-123");
        Instant noticed = Instant.now().minus(7, ChronoUnit.HOURS);

        String json = post(staff, BASE + "/incidents", incident("Leaked API key " + suffix(), "HIGH", noticed, true))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.certinState").value("OVERDUE"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$.id");
        // PostgreSQL rounds (not truncates) to microseconds, so allow one microsecond of difference.
        assertThat(Instant.parse(JsonPath.read(json, "$.certinDueAt")))
                .isCloseTo(noticed.plus(6, ChronoUnit.HOURS), within(1, ChronoUnit.MICROS));

        post(staff, BASE + "/incidents", incident("Future", "HIGH", Instant.now().plus(2, ChronoUnit.DAYS), true))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SECURITY_DATE_FUTURE"));
        post(staff, BASE + "/incidents", incident("ab", "HIGH", noticed, true)).andExpect(status().isBadRequest());

        put(staff, BASE + "/incidents/" + id, incidentUpdate("Leaked API key", "RESOLVED", true), "\"1\"")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SECURITY_INCIDENT_REPORT_FIRST"));
        action(staff, BASE + "/incidents/" + id + "/certin-report",
                "{\"reportedAt\":\"%s\",\"reference\":\"CIVN-1\"}".formatted(noticed.minus(1, ChronoUnit.HOURS)), "\"1\"")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SECURITY_REPORT_BEFORE_DETECTION"));
        action(staff, BASE + "/incidents/" + id + "/certin-report", "{\"reference\":\" \"}", "\"1\"")
                .andExpect(status().isBadRequest());
        action(staff, BASE + "/incidents/" + id + "/certin-report", "{\"reference\":\"CIVN-2026-0001\"}", "\"1\"")
                .andExpect(status().isOk()).andExpect(jsonPath("$.certinState").value("REPORTED_LATE"));
        action(staff, BASE + "/incidents/" + id + "/certin-report", "{\"reference\":\"CIVN-2026-0002\"}", "\"2\"")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SECURITY_INCIDENT_ALREADY_REPORTED"));
        put(staff, BASE + "/incidents/" + id, incidentUpdate("Leaked API key", "RESOLVED", true), "\"2\"")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.resolvedAt").isNotEmpty());

        String plain = post(staff, BASE + "/incidents", incident("Phishing attempt " + suffix(), "LOW", null, false))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.certinState").value("NOT_REPORTABLE"))
                .andReturn().getResponse().getContentAsString();
        action(staff, BASE + "/incidents/" + JsonPath.read(plain, "$.id") + "/certin-report", "{\"reference\":\"X1\"}", "\"1\"")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SECURITY_INCIDENT_NOT_REPORTABLE"));

        String fresh = post(staff, BASE + "/incidents", incident("Fresh " + suffix(), "HIGH", Instant.now(), true))
                .andExpect(jsonPath("$.certinState").value("DUE")).andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(fresh, "$.certinMinutesLeft")).isBetween(300, 360);
        get(staff, BASE + "/overview").andExpect(jsonPath("$.reportsDue").isNumber())
                .andExpect(jsonPath("$.retention.meetsRequirement").value(true));
        get(staff, BASE + "/incidents?status=RESOLVED").andExpect(jsonPath("$.items[?(@.id=='" + id + "')]").isNotEmpty());
    }

    @Test
    void releaseReviewsCoverEveryAsvsChapterAndClearOnlyWhenAllPass() throws Exception {
        String staff = login("admin@platform.test", "platform-pass-123");
        String label = "v" + suffix();
        post(staff, BASE + "/release-reviews", "{\"releaseLabel\":\"bad label!\"}").andExpect(status().isBadRequest());
        String json = post(staff, BASE + "/release-reviews", "{\"releaseLabel\":\"%s\"}".formatted(label))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.checks.length()").value(14))
                .andExpect(jsonPath("$.summary.pending").value(14)).andExpect(jsonPath("$.summary.cleared").value(false))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$.summary.id");
        post(staff, BASE + "/release-reviews", "{\"releaseLabel\":\"%s\"}".formatted(label))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SECURITY_REVIEW_EXISTS"));

        put(staff, BASE + "/release-reviews/" + id + "/checks/V2", "{\"result\":\"FAIL\",\"note\":\"\"}", null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SECURITY_CHECK_NOTE_REQUIRED"));
        put(staff, BASE + "/release-reviews/" + id + "/checks/V99", "{\"result\":\"PASS\"}", null)
                .andExpect(status().isNotFound());
        put(staff, BASE + "/release-reviews/" + id + "/checks/V2", "{\"result\":\"FAIL\",\"note\":\"No lockout\"}", null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.summary.failed").value(1));
        for (int i = 1; i <= 14; i++) {
            put(staff, BASE + "/release-reviews/" + id + "/checks/V" + i, "{\"result\":\"%s\"}".formatted(i == 12 ? "NOT_APPLICABLE" : "PASS"), null)
                    .andExpect(status().isOk());
        }
        get(staff, BASE + "/release-reviews/" + id).andExpect(jsonPath("$.summary.cleared").value(true))
                .andExpect(jsonPath("$.summary.passed").value(14));
        get(staff, BASE + "/release-reviews").andExpect(jsonPath("$.items[?(@.releaseLabel=='" + label + "')]").isNotEmpty());
        get(staff, BASE + "/release-reviews/" + UUID.randomUUID()).andExpect(status().isNotFound());
    }

    @Test
    void certificationsControlsAndRetentionLimitsAreChecked() throws Exception {
        String staff = login("admin@platform.test", "platform-pass-123");
        String vapt = get(staff, BASE + "/certifications").andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3)).andReturn().getResponse().getContentAsString();
        String v = first(vapt, "$.items[?(@.code=='VAPT')].version").toString();
        put(staff, BASE + "/certifications/VAPT", "{\"status\":\"DONE\"}", "\"" + v + "\"").andExpect(status().isBadRequest());
        put(staff, BASE + "/certifications/VAPT", "{\"status\":\"CERTIFIED\",\"lastOn\":\"2999-01-01\"}", "\"" + v + "\"")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SECURITY_DATE_FUTURE"));
        put(staff, BASE + "/certifications/VAPT", "{\"status\":\"CERTIFIED\",\"lastOn\":\"2025-01-10\",\"note\":\"Round 1\"}", "\"" + v + "\"")
                .andExpect(status().isOk()).andExpect(jsonPath("$.nextDueOn").value("2026-01-10"))
                .andExpect(jsonPath("$.overdue").value(true));
        put(staff, BASE + "/certifications/NOPE", "{\"status\":\"READY\"}", "\"1\"").andExpect(status().isNotFound());

        get(staff, BASE + "/controls").andExpect(jsonPath("$.items.length()").value(16))
                .andExpect(jsonPath("$.items[?(@.code=='signed_images')].status").value(org.hamcrest.Matchers.contains("NOT_APPLICABLE")));
        put(staff, BASE + "/controls/protected_branches", "{\"status\":\"BROKEN\"}", "\"1\"").andExpect(status().isBadRequest());
        put(staff, BASE + "/controls/protected_branches", "{\"status\":\"IN_PLACE\",\"evidence\":\"Ruleset imported\"}", "\"1\"")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_PLACE"));
        put(staff, BASE + "/controls/nope", "{\"status\":\"IN_PLACE\"}", "\"1\"").andExpect(status().isNotFound());

        String settings = get(staff, BASE + "/overview").andReturn().getResponse().getContentAsString();
        int keepV = ((Number) first(settings, "$.settings[?(@.code=='security_event_keep_days')].version")).intValue();
        put(staff, BASE + "/settings/security_event_keep_days", "{\"value\":90}", "\"" + keepV + "\"")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SECURITY_RETENTION_BELOW_REQUIRED"));
        put(staff, BASE + "/settings/security_event_keep_days", "{\"value\":0}", "\"" + keepV + "\"").andExpect(status().isBadRequest());
        put(staff, BASE + "/settings/nope_setting", "{\"value\":9}", "\"1\"").andExpect(status().isNotFound());
        put(staff, BASE + "/settings/security_event_keep_days", "{\"value\":400}", "\"" + keepV + "\"").andExpect(status().isOk());
        put(staff, BASE + "/settings/security_event_keep_days", "{\"value\":365}", "\"" + (keepV + 1) + "\"").andExpect(status().isOk());
    }

    @Test
    void detectionRulesTurnSignalsAndAuditRowsIntoAlertsStaffCanHandle() throws Exception {
        String staff = login("admin@platform.test", "platform-pass-123");
        SignedUp tenant = CrossTenantSupport.signUp(mvc, "secmon", "security-terms");

        // Brute force: ten failed sign-ins from one address (the secret a person typed is never stored).
        for (int i = 0; i < 10; i++) {
            mvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"identifier\":\"nobody%d@example.com\",\"password\":\"wrong-secret-%d\"}".formatted(i, i))
                    .with(r -> { r.setRemoteAddr("203.0.113.9"); return r; })).andExpect(status().isUnauthorized());
        }
        // Cross-realm: a business token on a staff endpoint, three times.
        for (int i = 0; i < 3; i++) {
            mvc.perform(MockMvcRequestBuilders.get(BASE + "/overview").header("Authorization", tenant.bearer()))
                    .andExpect(status().isForbidden());
        }
        // Impossible travel (three networks), mass export (21 downloads) and an admin change, from the audit log.
        UUID user = tenant.userId();
        for (String ip : List.of("198.51.100.1", "198.51.100.2", "198.51.100.3")) {
            insertAudit(tenant.tenantId(), user, "SIGN_IN", ip);
        }
        for (int i = 0; i < 21; i++) {
            insertAudit(tenant.tenantId(), user, "EXPORT", "198.51.100.1");
        }
        insertAudit(tenant.tenantId(), user, "GRANT", "198.51.100.1");
        admin.jdbc().update("update security_detection_rule set outside_from = 0, outside_to = 0 where code = 'ADMIN_OUTSIDE_HOURS'");

        int opened = TenantContext.callAsSystem(monitoring::evaluate);
        assertThat(opened).isGreaterThanOrEqualTo(5);
        assertThat(TenantContext.callAsSystem(monitoring::evaluate)).isZero(); // the same hits don't alert twice

        String alerts = get(staff, BASE + "/alerts?status=OPEN").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        for (String rule : List.of("BRUTE_FORCE", "CROSS_TENANT_ATTEMPT", "IMPOSSIBLE_TRAVEL", "MASS_EXPORT", "ADMIN_OUTSIDE_HOURS")) {
            assertThat((List<?>) JsonPath.read(alerts, "$.items[?(@.ruleCode=='" + rule + "')]")).as(rule).isNotEmpty();
        }
        assertThat((List<?>) JsonPath.read(alerts, "$.items[?(@.ruleCode=='BRUTE_FORCE' && @.subject=='203.0.113.9')]")).hasSize(1);
        assertThat((List<?>) JsonPath.read(alerts, "$.items[?(@.ruleCode=='MASS_EXPORT' && @.subject=='" + user + "')]")).hasSize(1);
        // Nothing the person typed ended up in the log.
        assertThat(admin.jdbc().queryForObject("select count(*) from security_event where detail ilike '%wrong-secret%' or detail ilike '%nobody%'", Long.class)).isZero();
        assertThat(admin.jdbc().queryForObject("select count(*) from security_alert where detail ilike '%wrong-secret%'", Long.class)).isZero();

        String id = (String) first(alerts, "$.items[?(@.ruleCode=='MASS_EXPORT' && @.subject=='" + user + "')].id");
        post(staff, BASE + "/alerts/" + id + "/handle", "{\"status\":\"OPEN\"}").andExpect(status().isBadRequest());
        post(staff, BASE + "/alerts/" + id + "/handle", "{\"status\":\"ACKNOWLEDGED\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACKNOWLEDGED")).andExpect(jsonPath("$.tenantName").isNotEmpty());
        post(staff, BASE + "/alerts/" + id + "/handle", "{\"status\":\"ACKNOWLEDGED\"}").andExpect(status().isConflict());
        post(staff, BASE + "/alerts/" + id + "/handle", "{\"status\":\"RESOLVED\"}").andExpect(status().isOk());
        post(staff, BASE + "/alerts/" + id + "/handle", "{\"status\":\"RESOLVED\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SECURITY_ALERT_CLOSED"));
        post(staff, BASE + "/alerts/" + UUID.randomUUID() + "/handle", "{\"status\":\"RESOLVED\"}").andExpect(status().isNotFound());

        // A switched-off rule stays quiet; limits are validated.
        String rules = get(staff, BASE + "/detection-rules").andExpect(jsonPath("$.items[*].code").value(org.hamcrest.Matchers.containsInAnyOrder("BRUTE_FORCE",
                "TOKEN_REUSE", "IMPOSSIBLE_TRAVEL", "MASS_EXPORT", "CROSS_TENANT_ATTEMPT", "ADMIN_OUTSIDE_HOURS", "BREAK_GLASS",
                "BREAK_GLASS_UNREVIEWED"))).andReturn().getResponse().getContentAsString();
        long ver = ((Number) first(rules, "$.items[?(@.code=='MASS_EXPORT')].version")).longValue();
        put(staff, BASE + "/detection-rules/MASS_EXPORT", "{\"enabled\":true,\"threshold\":0,\"windowMinutes\":60}", "\"" + ver + "\"")
                .andExpect(status().isBadRequest());
        put(staff, BASE + "/detection-rules/MASS_EXPORT", "{\"enabled\":false,\"threshold\":20,\"windowMinutes\":60}", "\"" + ver + "\"")
                .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        put(staff, BASE + "/detection-rules/MASS_EXPORT", "{\"enabled\":true,\"threshold\":20,\"windowMinutes\":60}", "\"" + ver + "\"")
                .andExpect(status().isConflict());
        put(staff, BASE + "/detection-rules/NO_SUCH_RULE", "{\"enabled\":true,\"threshold\":20,\"windowMinutes\":60}", "\"1\"")
                .andExpect(status().isNotFound());
        put(staff, BASE + "/detection-rules/MASS_EXPORT", "{\"enabled\":true,\"threshold\":20,\"windowMinutes\":60}", "\"" + (ver + 1) + "\"")
                .andExpect(status().isOk());
    }

    @Test
    void oldEventsArePurgedAfterTheKeepWindowAndRecentOnesStay() {
        UUID old = UUID.randomUUID();
        UUID recent = UUID.randomUUID();
        admin.jdbc().update("insert into security_event (id, at, kind, detail) values (?, now() - interval '400 days', 'LOGIN_FAILED', 'old')", old);
        admin.jdbc().update("insert into security_event (id, at, kind, detail) values (?, now() - interval '200 days', 'LOGIN_FAILED', 'recent')", recent);
        TenantContext.runAsSystem(() -> monitoring.purge());
        assertThat(admin.jdbc().queryForObject("select count(*) from security_event where id = ?", Long.class, old)).isZero();
        assertThat(admin.jdbc().queryForObject("select count(*) from security_event where id = ?", Long.class, recent)).isEqualTo(1);
    }

    @Test
    void onlyStaffWithThePermissionGetIn() throws Exception {
        String email = "secview-" + UUID.randomUUID() + "@platform.test";
        staffWith(email, "platform.security.view");
        String viewer = login(email, "staff-pass-12345");
        String noPermission = "secnone-" + UUID.randomUUID() + "@platform.test";
        staffWith(noPermission, "platform.release.view");
        String none = login(noPermission, "staff-pass-12345");
        SignedUp tenant = CrossTenantSupport.signUp(mvc, "secx", "security-terms");

        get(viewer, BASE + "/overview").andExpect(status().isOk());
        get(viewer, BASE + "/alerts").andExpect(status().isOk());
        get(viewer, BASE + "/detection-rules").andExpect(status().isOk());
        post(viewer, BASE + "/findings", finding("VAPT", "LOW", "Verbose error page", "2026-12-01"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        post(viewer, BASE + "/alerts/" + UUID.randomUUID() + "/handle", "{\"status\":\"RESOLVED\"}").andExpect(status().isForbidden());
        get(none, BASE + "/overview").andExpect(status().isForbidden());
        mvc.perform(MockMvcRequestBuilders.get(BASE + "/overview")).andExpect(status().isUnauthorized());
        // Cross-tenant: a business token never reaches the staff realm, and staff tokens never reach a business's data.
        for (String path : List.of("/overview", "/findings", "/incidents", "/alerts", "/detection-rules", "/release-reviews", "/certifications", "/controls")) {
            mvc.perform(MockMvcRequestBuilders.get(BASE + path).header("Authorization", tenant.bearer())).andExpect(status().isForbidden());
        }
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/feature-flags").header("Authorization", "Bearer " + viewer)).andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- helpers

    private void insertAudit(UUID tenantId, UUID userId, String action, String ip) {
        admin.jdbc().update("""
                insert into audit_log (id, tenant_id, user_id, action, entity_type, summary, ip, at)
                values (?, ?, ?, ?, 'USER', 'synthetic', ?, now())""", UUID.randomUUID(), tenantId, userId, action, ip);
    }

    private static Object first(String json, String path) {
        return ((List<?>) JsonPath.read(json, path)).get(0);
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private static String finding(String source, String severity, String title, String foundOn) {
        return "{\"source\":\"%s\",\"severity\":\"%s\",\"title\":\"%s\",\"detail\":\"\",\"reference\":\"\",\"foundOn\":\"%s\"}"
                .formatted(source, severity, title, foundOn);
    }

    private static String update(String severity, String title, String status, String detail) {
        return "{\"severity\":\"%s\",\"title\":\"%s\",\"detail\":\"%s\",\"reference\":\"\",\"status\":\"%s\"}".formatted(severity, title, detail, status);
    }

    private static String incident(String title, String severity, Instant detectedAt, boolean reportable) {
        return "{\"title\":\"%s\",\"summary\":\"\",\"severity\":\"%s\",%s\"certinReportable\":%s}".formatted(title, severity,
                detectedAt == null ? "" : "\"detectedAt\":\"" + detectedAt + "\",", reportable);
    }

    private static String incidentUpdate(String title, String status, boolean reportable) {
        return "{\"title\":\"%s\",\"summary\":\"\",\"severity\":\"HIGH\",\"status\":\"%s\",\"certinReportable\":%s}".formatted(title, status, reportable);
    }

    private ResultActions get(String token, String url) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.get(url).header("Authorization", bearer(token)));
    }

    private ResultActions post(String token, String url, String body) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post(url).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions put(String token, String url, String body, String ifMatch) throws Exception {
        MockHttpServletRequestBuilder req = MockMvcRequestBuilders.put(url).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(body);
        if (ifMatch != null) {
            req.header("If-Match", ifMatch);
        }
        return mvc.perform(req);
    }

    private ResultActions action(String token, String url, String body, String ifMatch) throws Exception {
        MockHttpServletRequestBuilder req = MockMvcRequestBuilders.post(url).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(body);
        if (ifMatch != null) {
            req.header("If-Match", ifMatch);
        }
        return mvc.perform(req);
    }

    private void staffWith(String email, String permission) {
        UUID id = UUID.randomUUID();
        admin.jdbc().update("""
                insert into platform_user (id, email, full_name, password_hash, created_at, updated_at)
                values (?, ?, 'Staff', ?, now(), now())""", id, email, passwordEncoder.encode("staff-pass-12345"));
        admin.jdbc().update("insert into platform_user_permission (user_id, permission_code) values (?, ?)", id, permission);
    }

    private String login(String email, String password) throws Exception {
        String json = mvc.perform(MockMvcRequestBuilders.post("/api/v1/platform/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.accessToken");
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
