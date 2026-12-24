package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Certification;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Check;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Choice;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Control;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Finding;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Incident;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.ReviewRow;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Setting;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Severity;
import com.setupsworks.marunthagam.security.PlatformAccess;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * /platform/security (PLT-44): the findings register (VAPT and scan results, each with a patch deadline from its
 * severity), the incident register with the CERT-In reporting clock, certification status (ISO 27001, VAPT, ASVS L2),
 * per-release ASVS L2 reviews, the supply-chain / edge / SDLC controls (SEC-08, SEC-10, SEC-14), and the numbers
 * behind them. Rules: R-24 (6 hours to report, 180 days of logs in India; confidence B, awaiting sign-off), patch
 * SLAs from SECURITY.md control 21; every number is a row in {@code security_setting} / {@code security_severity}.
 * Every change by staff is a {@code platform_change} row.
 */
@Service
public class SecurityAssuranceService {

    static final String VIEW = "platform.security.view";
    static final String MANAGE = "platform.security.manage";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final int LIST_LIMIT = 200;
    private static final Set<String> FINDING_STATUS = Set.of("OPEN", "IN_PROGRESS", "FIXED", "ACCEPTED_RISK");
    private static final Set<String> INCIDENT_STATUS = Set.of("OPEN", "CONTAINED", "RESOLVED");
    private static final Set<String> CERT_STATUS = Set.of("NOT_STARTED", "IN_PROGRESS", "READY", "CERTIFIED");
    private static final Set<String> CONTROL_STATUS = Set.of("IN_PLACE", "PARTIAL", "NOT_YET", "NOT_APPLICABLE");
    private static final Set<String> CHECK_RESULT = Set.of("PENDING", "PASS", "FAIL", "NOT_APPLICABLE");

    @io.swagger.v3.oas.annotations.media.Schema(name = "SecurityOptions")
    public record Options(List<Severity> severities, List<Choice> sources, List<Choice> chapters,
            List<String> findingStatuses, List<String> incidentStatuses, List<String> certificationStatuses,
            List<String> controlStatuses, List<String> checkResults) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "SecurityIncidentView")
    public record IncidentView(UUID id, String title, String summary, String severity, String status, Instant detectedAt,
            boolean certinReportable, Instant certinDueAt, Instant certinReportedAt, String certinReference,
            String certinState, Long certinMinutesLeft, Instant resolvedAt, long version) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "SecurityCertificationView")
    public record CertificationView(String code, String label, String status, LocalDate targetOn, LocalDate lastOn,
            LocalDate nextDueOn, boolean overdue, String note, long version) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "SecurityReviewSummary")
    public record ReviewSummary(UUID id, String releaseLabel, Instant createdAt, int passed, int failed, int pending,
            boolean cleared) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "SecurityReviewDetail")
    public record ReviewDetail(ReviewSummary summary, List<Check> checks, long version) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "SecurityRetention")
    public record Retention(int keepDays, int requiredDays, long events, Instant oldestEvent, boolean meetsRequirement) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "SecurityOverview")
    public record Overview(long openFindings, long overdueFindings, Map<String, Long> openBySeverity, long openIncidents,
            long reportsDue, long reportsOverdue, long openAlerts, Map<String, Long> controlsByStatus,
            List<CertificationView> certifications, List<Setting> settings, Retention retention) {
    }

    private final SecurityStore store;
    private final ReleaseStore changes;
    private final PlatformAccess access;
    private final Clock clock;
    private final org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate jdbc;

    SecurityAssuranceService(SecurityStore store, ReleaseStore changes, PlatformAccess access, Clock clock,
            org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate jdbc) {
        this.store = store;
        this.changes = changes;
        this.access = access;
        this.clock = clock;
        this.jdbc = jdbc;
    }

    private LocalDate today() {
        return clock.instant().atZone(IST).toLocalDate();
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }

    private static MarunthagamException notFound(String code, String message) {
        return new MarunthagamException(HttpStatus.NOT_FOUND, code, message);
    }

    private static MarunthagamException conflict(String code, String message) {
        return new MarunthagamException(HttpStatus.CONFLICT, code, message);
    }

    private static MarunthagamException versionConflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this. Reload and try again.");
    }

    private void log(UUID staff, String action, String subject, String summary) {
        changes.logChange(staff, action, subject, summary, clock.instant());
    }

    // ---------------------------------------------------------------- reads
    @Transactional(readOnly = true)
    public Options options() {
        access.require(VIEW);
        return new Options(store.severities(), store.sources(), store.chapters(), List.copyOf(FINDING_STATUS.stream().sorted().toList()),
                List.of("OPEN", "CONTAINED", "RESOLVED"), List.of("NOT_STARTED", "IN_PROGRESS", "READY", "CERTIFIED"),
                List.of("IN_PLACE", "PARTIAL", "NOT_YET", "NOT_APPLICABLE"), List.of("PENDING", "PASS", "FAIL", "NOT_APPLICABLE"));
    }

    @Transactional(readOnly = true)
    public Overview overview() {
        access.require(VIEW);
        Instant now = clock.instant();
        LocalDate today = today();
        Map<String, Long> bySeverity = new LinkedHashMap<>();
        for (Severity s : store.severities()) {
            bySeverity.put(s.code(), 0L);
        }
        bySeverity.putAll(store.countBy("select severity, count(*) from security_finding where status in ('OPEN', 'IN_PROGRESS') group by severity",
                new MapSqlParameterSource()));
        long open = bySeverity.values().stream().mapToLong(Long::longValue).sum();
        Long overdue = jdbc.queryForObject("select count(*) from security_finding where status in ('OPEN', 'IN_PROGRESS') and due_on < :t",
                new MapSqlParameterSource("t", java.sql.Date.valueOf(today)), Long.class);
        List<Incident> incidents = store.incidents(null, LIST_LIMIT);
        long openIncidents = incidents.stream().filter(i -> !"RESOLVED".equals(i.status())).count();
        long due = incidents.stream().filter(i -> "DUE".equals(certinState(i, now))).count();
        long late = incidents.stream().filter(i -> "OVERDUE".equals(certinState(i, now))).count();
        Long alerts = jdbc.queryForObject("select count(*) from security_alert where status = 'OPEN'", new MapSqlParameterSource(), Long.class);
        Map<String, Long> controls = new LinkedHashMap<>();
        for (Control c : store.controls()) {
            controls.merge(c.status(), 1L, Long::sum);
        }
        List<Setting> settings = store.settings();
        int keep = settings.stream().filter(s -> s.code().equals("security_event_keep_days")).findFirst().map(Setting::value).orElse(0);
        int required = settings.stream().filter(s -> s.code().equals("log_retention_days")).findFirst().map(Setting::value).orElse(0);
        return new Overview(open, overdue == null ? 0 : overdue, bySeverity, openIncidents, due, late,
                alerts == null ? 0 : alerts, controls, certifications0(settings, today), settings,
                new Retention(keep, required, store.countEvents(), store.oldestEvent(), keep >= required));
    }

    private List<CertificationView> certifications0(List<Setting> settings, LocalDate today) {
        int interval = settings.stream().filter(s -> s.code().equals("vapt_interval_days")).findFirst().map(Setting::value).orElse(365);
        return store.certifications().stream().map(c -> {
            LocalDate next = "VAPT".equals(c.code()) && c.lastOn() != null ? c.lastOn().plusDays(interval) : null;
            boolean overdue = "VAPT".equals(c.code()) && (next != null ? next.isBefore(today) : false);
            return new CertificationView(c.code(), c.label(), c.status(), c.targetOn(), c.lastOn(), next, overdue,
                    c.note(), c.version());
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<CertificationView> certifications() {
        access.require(VIEW);
        return certifications0(store.settings(), today());
    }

    @Transactional(readOnly = true)
    public List<Control> controls() {
        access.require(VIEW);
        return store.controls();
    }

    @Transactional(readOnly = true)
    public List<Finding> findings(String status, String source, String severity, String q) {
        access.require(VIEW);
        return store.findings(today(), status, source, severity, q, LIST_LIMIT);
    }

    @Transactional(readOnly = true)
    public List<IncidentView> incidents(String status) {
        access.require(VIEW);
        Instant now = clock.instant();
        return store.incidents(status, LIST_LIMIT).stream().map(i -> view(i, now)).toList();
    }

    @Transactional(readOnly = true)
    public List<ReviewSummary> reviews() {
        access.require(VIEW);
        return store.reviews().stream().map(r -> summary(r, store.checks(r.id()))).toList();
    }

    @Transactional(readOnly = true)
    public ReviewDetail review(UUID id) {
        access.require(VIEW);
        ReviewRow r = reviewOrThrow(id);
        List<Check> checks = store.checks(id);
        return new ReviewDetail(summary(r, checks), checks, r.version());
    }

    // ---------------------------------------------------------------- findings
    @Transactional
    public Finding createFinding(String source, String severity, String title, String detail, String reference,
            LocalDate foundOn) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        Severity sev = severityOrThrow(severity);
        if (store.sources().stream().noneMatch(c -> c.code().equals(source))) {
            throw bad("SECURITY_SOURCE_UNKNOWN", "Choose where this finding came from.");
        }
        LocalDate found = foundOn == null ? today() : foundOn;
        if (found.isAfter(today())) {
            throw bad("SECURITY_DATE_FUTURE", "The date can't be in the future.");
        }
        UUID id = Uuids.v7();
        store.insertFinding(id, source, sev.code(), title.trim(), clean(detail), clean(reference), found,
                found.plusDays(sev.patchDays()), staff, clock.instant());
        log(staff, "SECURITY_FINDING_ADD", id.toString(), "Recorded a " + sev.code().toLowerCase() + " finding: " + title.trim());
        return finding(id);
    }

    @Transactional
    public Finding updateFinding(UUID id, long version, String severity, String title, String detail, String reference,
            String status) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        Finding current = finding(id);
        Severity sev = severityOrThrow(severity);
        if (!FINDING_STATUS.contains(status)) {
            throw bad("SECURITY_STATUS_INVALID", "Choose a status.");
        }
        String d = clean(detail);
        boolean closed = status.equals("FIXED") || status.equals("ACCEPTED_RISK");
        if (status.equals("ACCEPTED_RISK") && d.length() < 10) {
            throw bad("SECURITY_RISK_REASON_REQUIRED", "Say why the risk is accepted (at least 10 characters in the details).");
        }
        // The deadline follows the severity from the day it was found; a closed finding keeps the day it closed.
        LocalDate due = current.foundOn().plusDays(sev.patchDays());
        LocalDate resolved = closed ? (current.resolvedOn() != null ? current.resolvedOn() : today()) : null;
        if (!store.updateFinding(id, version, sev.code(), title.trim(), d, clean(reference), status, due, resolved,
                staff, clock.instant())) {
            throw versionConflict();
        }
        log(staff, "SECURITY_FINDING_UPDATE", id.toString(), "Finding \"" + title.trim() + "\" is now " + status);
        return finding(id);
    }

    private Finding finding(UUID id) {
        return store.finding(id, today()).orElseThrow(() -> notFound("SECURITY_FINDING_NOT_FOUND", "That finding doesn't exist."));
    }

    private Severity severityOrThrow(String code) {
        return store.severities().stream().filter(s -> s.code().equals(code)).findFirst()
                .orElseThrow(() -> bad("SECURITY_SEVERITY_UNKNOWN", "Choose a severity."));
    }

    // ---------------------------------------------------------------- incidents
    @Transactional
    public IncidentView createIncident(String title, String summary, String severity, Instant detectedAt,
            boolean reportable) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        severityOrThrow(severity);
        Instant detected = detectedAt == null ? now : detectedAt;
        if (detected.isAfter(now.plusSeconds(60))) {
            throw bad("SECURITY_DATE_FUTURE", "The time can't be in the future.");
        }
        UUID id = Uuids.v7();
        store.insertIncident(id, title.trim(), clean(summary), severity, detected, reportable,
                reportable ? detected.plus(Duration.ofHours(reportHours())) : null, staff, now);
        log(staff, "SECURITY_INCIDENT_ADD", id.toString(), "Opened incident: " + title.trim());
        return view(incident(id), now);
    }

    @Transactional
    public IncidentView updateIncident(UUID id, long version, String title, String summary, String severity,
            String status, boolean reportable) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        Incident cur = incident(id);
        severityOrThrow(severity);
        if (!INCIDENT_STATUS.contains(status)) {
            throw bad("SECURITY_STATUS_INVALID", "Choose a status.");
        }
        if (cur.certinReportedAt() != null && !reportable) {
            throw conflict("SECURITY_INCIDENT_ALREADY_REPORTED", "This incident was already reported to CERT-In.");
        }
        if (status.equals("RESOLVED") && reportable && cur.certinReportedAt() == null) {
            throw conflict("SECURITY_INCIDENT_REPORT_FIRST", "Report this incident to CERT-In before resolving it.");
        }
        Instant due = !reportable ? null : cur.certinDueAt() != null ? cur.certinDueAt()
                : cur.detectedAt().plus(Duration.ofHours(reportHours()));
        Instant resolved = status.equals("RESOLVED") ? (cur.resolvedAt() != null ? cur.resolvedAt() : now) : null;
        if (!store.updateIncident(id, version, title.trim(), clean(summary), severity, status, reportable, due, resolved,
                staff, now)) {
            throw versionConflict();
        }
        log(staff, "SECURITY_INCIDENT_UPDATE", id.toString(), "Incident \"" + title.trim() + "\" is now " + status);
        return view(incident(id), now);
    }

    @Transactional
    public IncidentView reportToCertIn(UUID id, long version, Instant reportedAt, String reference) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        Incident cur = incident(id);
        if (!cur.certinReportable()) {
            throw conflict("SECURITY_INCIDENT_NOT_REPORTABLE", "This incident isn't marked as reportable to CERT-In.");
        }
        if (cur.certinReportedAt() != null) {
            throw conflict("SECURITY_INCIDENT_ALREADY_REPORTED", "This incident was already reported to CERT-In.");
        }
        Instant when = reportedAt == null ? now : reportedAt;
        if (when.isBefore(cur.detectedAt())) {
            throw bad("SECURITY_REPORT_BEFORE_DETECTION", "The report can't be earlier than the time it was noticed.");
        }
        if (when.isAfter(now.plusSeconds(60))) {
            throw bad("SECURITY_DATE_FUTURE", "The time can't be in the future.");
        }
        if (!store.reportIncident(id, version, when, reference.trim(), staff, now)) {
            throw versionConflict();
        }
        log(staff, "SECURITY_INCIDENT_REPORT", id.toString(), "Reported incident \"" + cur.title() + "\" to CERT-In"
                + (when.isAfter(cur.certinDueAt()) ? " (late)" : ""));
        return view(incident(id), now);
    }

    private Incident incident(UUID id) {
        return store.incident(id).orElseThrow(() -> notFound("SECURITY_INCIDENT_NOT_FOUND", "That incident doesn't exist."));
    }

    private int reportHours() {
        return store.setting("certin_report_hours").map(Setting::value).orElse(6);
    }

    static String certinState(Incident i, Instant now) {
        if (!i.certinReportable()) {
            return "NOT_REPORTABLE";
        }
        if (i.certinReportedAt() != null) {
            return i.certinReportedAt().isAfter(i.certinDueAt()) ? "REPORTED_LATE" : "REPORTED_IN_TIME";
        }
        return now.isAfter(i.certinDueAt()) ? "OVERDUE" : "DUE";
    }

    private static IncidentView view(Incident i, Instant now) {
        String state = certinState(i, now);
        Long left = state.equals("DUE") || state.equals("OVERDUE") ? Duration.between(now, i.certinDueAt()).toMinutes() : null;
        return new IncidentView(i.id(), i.title(), i.summary(), i.severity(), i.status(), i.detectedAt(),
                i.certinReportable(), i.certinDueAt(), i.certinReportedAt(), i.certinReference(), state, left,
                i.resolvedAt(), i.version());
    }

    // ---------------------------------------------------------------- certifications, controls, settings
    @Transactional
    public CertificationView updateCertification(String code, long version, String status, LocalDate targetOn,
            LocalDate lastOn, String note) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        if (!CERT_STATUS.contains(status)) {
            throw bad("SECURITY_STATUS_INVALID", "Choose a status.");
        }
        if (lastOn != null && lastOn.isAfter(today())) {
            throw bad("SECURITY_DATE_FUTURE", "The date can't be in the future.");
        }
        if (store.certifications().stream().noneMatch(c -> c.code().equals(code))) {
            throw notFound("SECURITY_CERTIFICATION_NOT_FOUND", "That certification doesn't exist.");
        }
        if (!store.updateCertification(code, version, status, targetOn, lastOn, clean(note), staff, clock.instant())) {
            throw versionConflict();
        }
        log(staff, "SECURITY_CERTIFICATION_UPDATE", code, code + " is now " + status);
        return certifications0(store.settings(), today()).stream().filter(c -> c.code().equals(code)).findFirst().orElseThrow();
    }

    @Transactional
    public Control updateControl(String code, long version, String status, String evidence) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        if (!CONTROL_STATUS.contains(status)) {
            throw bad("SECURITY_STATUS_INVALID", "Choose a status.");
        }
        if (store.controls().stream().noneMatch(c -> c.code().equals(code))) {
            throw notFound("SECURITY_CONTROL_NOT_FOUND", "That control doesn't exist.");
        }
        if (!store.updateControl(code, version, status, clean(evidence), staff, clock.instant())) {
            throw versionConflict();
        }
        log(staff, "SECURITY_CONTROL_UPDATE", code, "Control " + code + " is now " + status);
        return store.controls().stream().filter(c -> c.code().equals(code)).findFirst().orElseThrow();
    }

    @Transactional
    public List<Setting> updateSetting(String code, long version, int value) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        Setting cur = store.setting(code).orElseThrow(() -> notFound("SECURITY_SETTING_NOT_FOUND", "That setting doesn't exist."));
        if (value < 1 || value > 3650) {
            throw bad("SECURITY_SETTING_RANGE", "Use a number from 1 to 3650.");
        }
        // CERT-In asks for 180 days of logs in India; the purge window may never be shorter than the requirement.
        if (code.equals("security_event_keep_days") && value < store.setting("log_retention_days").orElse(cur).value()) {
            throw bad("SECURITY_RETENTION_BELOW_REQUIRED", "Keep events at least as long as the log retention requirement.");
        }
        if (code.equals("log_retention_days") && value > store.setting("security_event_keep_days").orElse(cur).value()) {
            throw bad("SECURITY_RETENTION_BELOW_REQUIRED", "Raise how long events are kept first; it can't be shorter than the requirement.");
        }
        if (!store.updateSetting(code, version, value, staff, clock.instant())) {
            throw versionConflict();
        }
        log(staff, "SECURITY_SETTING_UPDATE", code, "Changed " + code + " to " + value);
        return store.settings();
    }

    // ---------------------------------------------------------------- ASVS release reviews
    @Transactional
    public ReviewDetail createReview(String releaseLabel) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        UUID id = Uuids.v7();
        if (!store.insertReview(id, releaseLabel.trim(), staff, clock.instant())) {
            throw conflict("SECURITY_REVIEW_EXISTS", "This release already has a review.");
        }
        log(staff, "SECURITY_REVIEW_ADD", releaseLabel.trim(), "Started the ASVS L2 review for " + releaseLabel.trim());
        return reviewDetail(id);
    }

    @Transactional
    public ReviewDetail setCheck(UUID id, String chapter, String result, String note) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        ReviewRow r = reviewOrThrow(id);
        if (!CHECK_RESULT.contains(result)) {
            throw bad("SECURITY_STATUS_INVALID", "Choose a result.");
        }
        String n = clean(note);
        if (result.equals("FAIL") && n.isBlank()) {
            throw bad("SECURITY_CHECK_NOTE_REQUIRED", "Say what failed.");
        }
        if (!store.updateCheck(id, chapter, result, n, staff, clock.instant())) {
            throw notFound("SECURITY_CHAPTER_NOT_FOUND", "That ASVS chapter doesn't exist.");
        }
        log(staff, "SECURITY_REVIEW_CHECK", r.releaseLabel(), r.releaseLabel() + " " + chapter + ": " + result);
        return reviewDetail(id);
    }

    private ReviewDetail reviewDetail(UUID id) {
        ReviewRow r = reviewOrThrow(id);
        List<Check> checks = store.checks(id);
        return new ReviewDetail(summary(r, checks), checks, r.version());
    }

    private ReviewRow reviewOrThrow(UUID id) {
        return store.review(id).orElseThrow(() -> notFound("SECURITY_REVIEW_NOT_FOUND", "That review doesn't exist."));
    }

    /** A release is cleared when every chapter is passed or not applicable. */
    private static ReviewSummary summary(ReviewRow r, List<Check> checks) {
        int passed = (int) checks.stream().filter(c -> c.result().equals("PASS") || c.result().equals("NOT_APPLICABLE")).count();
        int failed = (int) checks.stream().filter(c -> c.result().equals("FAIL")).count();
        int pending = (int) checks.stream().filter(c -> c.result().equals("PENDING")).count();
        return new ReviewSummary(r.id(), r.releaseLabel(), r.createdAt(), passed, failed, pending,
                failed == 0 && pending == 0 && !checks.isEmpty());
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim();
    }
}
