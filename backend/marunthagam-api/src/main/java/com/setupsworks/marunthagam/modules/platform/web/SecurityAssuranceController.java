package com.setupsworks.marunthagam.modules.platform.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Alert;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Control;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Finding;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Rule;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Setting;
import com.setupsworks.marunthagam.modules.platform.service.SecurityAssuranceService;
import com.setupsworks.marunthagam.modules.platform.service.SecurityAssuranceService.CertificationView;
import com.setupsworks.marunthagam.modules.platform.service.SecurityAssuranceService.IncidentView;
import com.setupsworks.marunthagam.modules.platform.service.SecurityAssuranceService.Options;
import com.setupsworks.marunthagam.modules.platform.service.SecurityAssuranceService.Overview;
import com.setupsworks.marunthagam.modules.platform.service.SecurityAssuranceService.ReviewDetail;
import com.setupsworks.marunthagam.modules.platform.service.SecurityAssuranceService.ReviewSummary;
import com.setupsworks.marunthagam.modules.platform.service.SecurityMonitoringService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * /platform/security (PLT-44, SEC-07; also shows the SEC-08 / SEC-10 / SEC-14 controls). Marunthagam staff only; needs
 * platform.security.view / .manage (checked in the services).
 */
@RestController
@Validated
@RequestMapping(path = "/api/v1/platform/security", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Platform security", description = "Marunthagam staff only (ADR-0020): findings, incidents and the CERT-In clock, "
        + "certifications, ASVS reviews per release, controls, detection rules and alerts.")
class SecurityAssuranceController {

    private static final String CODE = "^[A-Za-z][A-Za-z0-9_]{1,39}$";
    private static final String RELEASE = "^[A-Za-z0-9][A-Za-z0-9._-]{0,39}$";

    record FindingRequest(
            @NotBlank(message = "Choose where it came from.") @Size(max = 20) String source,
            @NotBlank(message = "Choose a severity.") @Size(max = 10) String severity,
            @NotBlank(message = "Enter a title.") @Size(min = 3, max = 160, message = "Use 3 to 160 characters.") String title,
            @Size(max = 1000, message = "Keep the details under 1000 characters.") String detail,
            @Size(max = 200, message = "Keep the reference under 200 characters.") String reference,
            LocalDate foundOn) {
    }

    record FindingUpdate(
            @NotBlank(message = "Choose a severity.") @Size(max = 10) String severity,
            @NotBlank(message = "Enter a title.") @Size(min = 3, max = 160, message = "Use 3 to 160 characters.") String title,
            @Size(max = 1000, message = "Keep the details under 1000 characters.") String detail,
            @Size(max = 200, message = "Keep the reference under 200 characters.") String reference,
            @NotBlank(message = "Choose a status.") @Size(max = 13) String status) {
    }

    record IncidentRequest(
            @NotBlank(message = "Enter a title.") @Size(min = 3, max = 160, message = "Use 3 to 160 characters.") String title,
            @Size(max = 1000, message = "Keep the summary under 1000 characters.") String summary,
            @NotBlank(message = "Choose a severity.") @Size(max = 10) String severity,
            Instant detectedAt,
            @NotNull(message = "Say whether CERT-In must be told.") Boolean certinReportable) {
    }

    record IncidentUpdate(
            @NotBlank(message = "Enter a title.") @Size(min = 3, max = 160, message = "Use 3 to 160 characters.") String title,
            @Size(max = 1000, message = "Keep the summary under 1000 characters.") String summary,
            @NotBlank(message = "Choose a severity.") @Size(max = 10) String severity,
            @NotBlank(message = "Choose a status.") @Size(max = 10) String status,
            @NotNull(message = "Say whether CERT-In must be told.") Boolean certinReportable) {
    }

    record ReportRequest(Instant reportedAt,
            @NotBlank(message = "Enter the CERT-In reference.") @Size(max = 100, message = "Keep the reference under 100 characters.") String reference) {
    }

    record CertificationRequest(
            @NotBlank(message = "Choose a status.") @Size(max = 12) String status, LocalDate targetOn, LocalDate lastOn,
            @Size(max = 500, message = "Keep the note under 500 characters.") String note) {
    }

    record ControlRequest(
            @NotBlank(message = "Choose a status.") @Size(max = 14) String status,
            @Size(max = 300, message = "Keep the evidence under 300 characters.") String evidence) {
    }

    record SettingRequest(@NotNull(message = "Enter a number.") @Min(value = 1, message = "Use a number from 1 to 3650.")
            @Max(value = 3650, message = "Use a number from 1 to 3650.") Integer value) {
    }

    record ReviewRequest(
            @NotBlank(message = "Enter the release.") @Pattern(regexp = RELEASE, message = "Use letters, digits, dots, dashes or underscores, up to 40.") String releaseLabel) {
    }

    record CheckRequest(
            @NotBlank(message = "Choose a result.") @Size(max = 14) String result,
            @Size(max = 500, message = "Keep the note under 500 characters.") String note) {
    }

    record RuleRequest(
            @NotNull(message = "Choose on or off.") Boolean enabled,
            @NotNull(message = "Enter a limit.") @Min(value = 1, message = "Use 1 to 100000.") @Max(value = 100000, message = "Use 1 to 100000.") Integer threshold,
            @NotNull(message = "Enter a window.") @Min(value = 1, message = "Use 1 minute to 7 days.") @Max(value = 10080, message = "Use 1 minute to 7 days.") Integer windowMinutes) {
    }

    record AlertRequest(@NotBlank(message = "Choose acknowledge or resolve.") @Size(max = 12) String status) {
    }

    record FindingList(List<Finding> items) {
    }

    record IncidentList(List<IncidentView> items) {
    }

    record CertificationList(List<CertificationView> items) {
    }

    record ControlList(List<Control> items) {
    }

    record ReviewList(List<ReviewSummary> items) {
    }

    record RuleList(List<Rule> items) {
    }

    record AlertList(List<Alert> items) {
    }

    record SettingList(List<Setting> items) {
    }

    private final SecurityAssuranceService service;
    private final SecurityMonitoringService monitoring;

    SecurityAssuranceController(SecurityAssuranceService service, SecurityMonitoringService monitoring) {
        this.service = service;
        this.monitoring = monitoring;
    }

    private static <T> ResponseEntity<T> versioned(HttpStatus status, T body, long version) {
        return ResponseEntity.status(status).header(HttpHeaders.ETAG, Versions.etag(version)).body(body);
    }

    @Operation(summary = "Choices for the page's forms", description = "Severities with patch days, finding sources, ASVS chapters, statuses.")
    @ApiResponse(responseCode = "200", description = "The choices")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    Options options() {
        return service.options();
    }

    @Operation(summary = "Numbers at a glance", description = "Open and overdue findings, CERT-In reports due, open alerts, controls, certifications, retention.")
    @ApiResponse(responseCode = "200", description = "The overview")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/overview")
    Overview overview() {
        return service.overview();
    }

    @Operation(summary = "Findings (VAPT and scan results)", description = "Open ones first, by deadline. At most 200.")
    @ApiResponse(responseCode = "200", description = "The findings")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/findings")
    FindingList findings(@RequestParam(required = false) @Size(max = 13) String status,
            @RequestParam(required = false) @Size(max = 20) String source,
            @RequestParam(required = false) @Size(max = 10) String severity,
            @RequestParam(required = false) @Size(max = 100) String q) {
        return new FindingList(service.findings(status, source, severity, q));
    }

    @Operation(summary = "Record a finding", description = "The deadline is the found date plus the severity's patch days.")
    @ApiResponse(responseCode = "201", description = "Created; ETag = version")
    @ApiResponse(responseCode = "400", description = "Field errors, SECURITY_SEVERITY_UNKNOWN, SECURITY_SOURCE_UNKNOWN, SECURITY_DATE_FUTURE")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @PostMapping(path = "/findings", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Finding> createFinding(@Valid @RequestBody FindingRequest r) {
        Finding f = service.createFinding(r.source(), r.severity(), r.title(), r.detail(), r.reference(), r.foundOn());
        return versioned(HttpStatus.CREATED, f, f.version());
    }

    @Operation(summary = "Change a finding", description = "If-Match: the finding's version. Accepting a risk needs a reason in the details.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors, SECURITY_STATUS_INVALID, SECURITY_RISK_REASON_REQUIRED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SECURITY_FINDING_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/findings/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Finding> updateFinding(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody FindingUpdate r) {
        Finding f = service.updateFinding(id, Versions.fromIfMatch(ifMatch), r.severity(), r.title(), r.detail(),
                r.reference(), r.status());
        return versioned(HttpStatus.OK, f, f.version());
    }

    @Operation(summary = "Incident register", description = "Open ones first. Each reportable one carries the CERT-In clock.")
    @ApiResponse(responseCode = "200", description = "The incidents")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/incidents")
    IncidentList incidents(@RequestParam(required = false) @Size(max = 10) String status) {
        return new IncidentList(service.incidents(status));
    }

    @Operation(summary = "Open an incident", description = "A reportable incident gets a CERT-In deadline = noticed time + the configured hours (6, R-24).")
    @ApiResponse(responseCode = "201", description = "Created; ETag = version")
    @ApiResponse(responseCode = "400", description = "Field errors, SECURITY_SEVERITY_UNKNOWN, SECURITY_DATE_FUTURE")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @PostMapping(path = "/incidents", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<IncidentView> createIncident(@Valid @RequestBody IncidentRequest r) {
        IncidentView v = service.createIncident(r.title(), r.summary(), r.severity(), r.detectedAt(), r.certinReportable());
        return versioned(HttpStatus.CREATED, v, v.version());
    }

    @Operation(summary = "Change an incident", description = "If-Match: the incident's version. A reportable incident can't be resolved before it is reported.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors, SECURITY_STATUS_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SECURITY_INCIDENT_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "SECURITY_INCIDENT_REPORT_FIRST, SECURITY_INCIDENT_ALREADY_REPORTED, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/incidents/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<IncidentView> updateIncident(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody IncidentUpdate r) {
        IncidentView v = service.updateIncident(id, Versions.fromIfMatch(ifMatch), r.title(), r.summary(), r.severity(),
                r.status(), r.certinReportable());
        return versioned(HttpStatus.OK, v, v.version());
    }

    @Operation(summary = "Record the CERT-In report", description = "If-Match: the incident's version. Late reports are kept and marked late.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors, SECURITY_REPORT_BEFORE_DETECTION, SECURITY_DATE_FUTURE")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SECURITY_INCIDENT_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "SECURITY_INCIDENT_NOT_REPORTABLE, SECURITY_INCIDENT_ALREADY_REPORTED, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/incidents/{id}/certin-report", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<IncidentView> reportIncident(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody ReportRequest r) {
        IncidentView v = service.reportToCertIn(id, Versions.fromIfMatch(ifMatch), r.reportedAt(), r.reference());
        return versioned(HttpStatus.OK, v, v.version());
    }

    @Operation(summary = "Certification status", description = "ISO 27001, VAPT (with the next due date) and ASVS L2.")
    @ApiResponse(responseCode = "200", description = "The certifications")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/certifications")
    CertificationList certifications() {
        return new CertificationList(service.certifications());
    }

    @Operation(summary = "Change a certification's status", description = "If-Match: its version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors, SECURITY_STATUS_INVALID, SECURITY_DATE_FUTURE")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SECURITY_CERTIFICATION_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/certifications/{code}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CertificationView> updateCertification(@PathVariable @Pattern(regexp = CODE) String code,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CertificationRequest r) {
        CertificationView v = service.updateCertification(code, Versions.fromIfMatch(ifMatch), r.status(), r.targetOn(),
                r.lastOn(), r.note());
        return versioned(HttpStatus.OK, v, v.version());
    }

    @Operation(summary = "Supply-chain, edge and SDLC controls (SEC-08, SEC-10, SEC-14)")
    @ApiResponse(responseCode = "200", description = "Each control with its status and evidence")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/controls")
    ControlList controls() {
        return new ControlList(service.controls());
    }

    @Operation(summary = "Change a control's status or evidence", description = "If-Match: its version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors, SECURITY_STATUS_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SECURITY_CONTROL_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/controls/{code}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Control> updateControl(@PathVariable @Pattern(regexp = "^[a-z][a-z0-9_]{1,39}$") String code,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody ControlRequest r) {
        Control c = service.updateControl(code, Versions.fromIfMatch(ifMatch), r.status(), r.evidence());
        return versioned(HttpStatus.OK, c, c.version());
    }

    @Operation(summary = "Change a limit (CERT-In hours, log retention, VAPT interval)", description = "If-Match: the setting's version.")
    @ApiResponse(responseCode = "200", description = "All settings")
    @ApiResponse(responseCode = "400", description = "Field errors, SECURITY_SETTING_RANGE, SECURITY_RETENTION_BELOW_REQUIRED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SECURITY_SETTING_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/settings/{code}", consumes = MediaType.APPLICATION_JSON_VALUE)
    SettingList updateSetting(@PathVariable @Pattern(regexp = "^[a-z][a-z0-9_]{2,39}$") String code,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody SettingRequest r) {
        return new SettingList(service.updateSetting(code, Versions.fromIfMatch(ifMatch), r.value()));
    }

    @Operation(summary = "ASVS L2 reviews, one per release", description = "Newest first, with how many chapters passed, failed or are pending.")
    @ApiResponse(responseCode = "200", description = "The reviews")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/release-reviews")
    ReviewList reviews() {
        return new ReviewList(service.reviews());
    }

    @Operation(summary = "Start a release's ASVS L2 review", description = "Creates one pending check per ASVS chapter.")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(responseCode = "400", description = "Field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "SECURITY_REVIEW_EXISTS")
    @PostMapping(path = "/release-reviews", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ReviewDetail> createReview(@Valid @RequestBody ReviewRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createReview(r.releaseLabel()));
    }

    @Operation(summary = "One review with its chapter checks")
    @ApiResponse(responseCode = "200", description = "The review")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SECURITY_REVIEW_NOT_FOUND")
    @GetMapping("/release-reviews/{id}")
    ReviewDetail review(@PathVariable UUID id) {
        return service.review(id);
    }

    @Operation(summary = "Record a chapter's result", description = "A failed chapter needs a note.")
    @ApiResponse(responseCode = "200", description = "The review")
    @ApiResponse(responseCode = "400", description = "Field errors, SECURITY_STATUS_INVALID, SECURITY_CHECK_NOTE_REQUIRED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SECURITY_REVIEW_NOT_FOUND, SECURITY_CHAPTER_NOT_FOUND")
    @PutMapping(path = "/release-reviews/{id}/checks/{chapter}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ReviewDetail setCheck(@PathVariable UUID id, @PathVariable @Pattern(regexp = "^V[0-9]{1,2}$") String chapter,
            @Valid @RequestBody CheckRequest r) {
        return service.setCheck(id, chapter, r.result(), r.note());
    }

    @Operation(summary = "Detection rules", description = "Brute force, token reuse, impossible travel, mass export, cross-tenant attempt, admin outside hours.")
    @ApiResponse(responseCode = "200", description = "The rules")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/detection-rules")
    RuleList rules() {
        return new RuleList(monitoring.rules());
    }

    @Operation(summary = "Switch a rule or change its limit and window", description = "If-Match: the rule's version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors, SECURITY_RULE_RANGE")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SECURITY_RULE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/detection-rules/{code}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Rule> updateRule(@PathVariable @Pattern(regexp = "^[A-Z][A-Z_]{1,29}$") String code,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody RuleRequest r) {
        Rule rule = monitoring.updateRule(code, Versions.fromIfMatch(ifMatch), r.enabled(), r.threshold(), r.windowMinutes());
        return versioned(HttpStatus.OK, rule, rule.version());
    }

    @Operation(summary = "Alerts", description = "Open ones first, newest first. Filter by status OPEN, ACKNOWLEDGED or RESOLVED.")
    @ApiResponse(responseCode = "200", description = "The alerts")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/alerts")
    AlertList alerts(@RequestParam(required = false) @Size(max = 12) String status) {
        return new AlertList(monitoring.alerts(status));
    }

    @Operation(summary = "Acknowledge or resolve an alert")
    @ApiResponse(responseCode = "200", description = "The alert")
    @ApiResponse(responseCode = "400", description = "Field errors, SECURITY_STATUS_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SECURITY_ALERT_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "SECURITY_ALERT_CLOSED")
    @PostMapping(path = "/alerts/{id}/handle", consumes = MediaType.APPLICATION_JSON_VALUE)
    Alert handleAlert(@PathVariable UUID id, @Valid @RequestBody AlertRequest r) {
        return monitoring.handleAlert(id, r.status());
    }
}
