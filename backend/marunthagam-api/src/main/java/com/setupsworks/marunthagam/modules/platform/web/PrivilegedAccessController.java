package com.setupsworks.marunthagam.modules.platform.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.Action;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.Approval;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.BreakGlassEvent;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.Elevation;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.Key;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.Setting;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.StaffRow;
import com.setupsworks.marunthagam.modules.platform.service.PrivilegedAccessService;
import com.setupsworks.marunthagam.modules.platform.service.PrivilegedAccessService.Options;
import com.setupsworks.marunthagam.modules.platform.service.PrivilegedAccessService.Overview;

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
 * /platform/privileged-access (SEC-06). Marunthagam staff only. Needs platform.privileged.view to read; .request to ask;
 * .approve to decide (never your own request); .manage for the switches, break-glass accounts and others' keys
 * (checked in the service).
 */
@RestController
@Validated
@RequestMapping(path = "/api/v1/platform/privileged", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Privileged access", description = "Marunthagam staff only (ADR-0020): hardware keys, just-in-time elevation, "
        + "two-person approval of destructive actions and break-glass accounts.")
class PrivilegedAccessController {

    private static final String CODE = "^[A-Z][A-Z_]{1,39}$";
    private static final String SETTING = "^[a-z][a-z0-9_]{2,39}$";

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedSettingRequest")

    record SettingRequest(@NotNull(message = "Enter a number.") @Min(value = 0, message = "Use a number from 0 to 100000.")
            @Max(value = 100000, message = "Use a number from 0 to 100000.") Integer value) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedActionRequest")

    record ActionRequest(@NotNull(message = "Choose yes or no.") Boolean elevationRequired,
            @NotNull(message = "Choose yes or no.") Boolean twoPerson) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "ElevationRequest")

    record ElevationRequest(
            @NotBlank(message = "Choose an action.") @Pattern(regexp = CODE, message = "Choose an action from the list.") String actionCode,
            @Min(value = 5, message = "Ask for at least 5 minutes.") @Max(value = 10080, message = "Ask for at most 7 days.") Integer minutes,
            @NotBlank(message = "Give a reason.") @Size(min = 10, max = 300, message = "Give a reason of 10 to 300 characters.") String reason) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "ElevationDecisionRequest")

    record DecisionRequest(@NotNull(message = "Choose approve or refuse.") Boolean approve,
            @Min(value = 5, message = "Grant at least 5 minutes.") @Max(value = 10080, message = "Grant at most 7 days.") Integer minutes,
            @Size(max = 300, message = "Keep the note under 300 characters.") String note) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "ApprovalRequest")

    record ApprovalRequest(
            @NotBlank(message = "Choose an action.") @Pattern(regexp = CODE, message = "Choose an action from the list.") String actionCode,
            @NotNull(message = "Choose the business.") UUID subjectId,
            @NotBlank(message = "Give a reason.") @Size(min = 10, max = 300, message = "Give a reason of 10 to 300 characters.") String reason) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "ApprovalDecisionRequest")

    record ApprovalDecision(@NotNull(message = "Choose approve or refuse.") Boolean approve,
            @Size(max = 300, message = "Keep the note under 300 characters.") String note) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "BreakGlassAccountRequest")

    record AccountRequest(
            @NotBlank(message = "Enter an email address.") @jakarta.validation.constraints.Email(message = "Enter a valid email address.")
            @Size(max = 254, message = "Use up to 254 characters.") String email,
            @NotBlank(message = "Enter a name.") @Size(min = 2, max = 120, message = "Use 2 to 120 characters.") String fullName,
            @NotBlank(message = "Enter a password.") @Size(min = 20, max = 200, message = "Use 20 to 200 characters.") String password) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedActiveRequest")

    record ActiveRequest(@NotNull(message = "Choose on or off.") Boolean active) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "BreakGlassReviewRequest")

    record ReviewRequest(@NotBlank(message = "Write what you checked.") @Size(min = 10, max = 300,
            message = "Write 10 to 300 characters.") String note) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedSettingList")

    record SettingList(List<Setting> items) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedActionList")

    record ActionList(List<Action> items) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedElevationList")

    record ElevationList(List<Elevation> items) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedApprovalList")

    record ApprovalList(List<Approval> items) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedStaffList")

    record StaffList(List<StaffRow> items) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedKeyView")

    record KeyView(UUID id, UUID userId, String staffName, String label, Instant createdAt, Instant lastUsedAt) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedKeyList")

    record KeyList(List<KeyView> items) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "BreakGlassEventList")

    record EventList(List<BreakGlassEvent> items) {
    }

    private final PrivilegedAccessService service;

    PrivilegedAccessController(PrivilegedAccessService service) {
        this.service = service;
    }

    private static <T> ResponseEntity<T> versioned(HttpStatus status, T body, long version) {
        return ResponseEntity.status(status).header(HttpHeaders.ETAG, Versions.etag(version)).body(body);
    }

    @Operation(summary = "Switches, gated actions and what this session can do")
    @ApiResponse(responseCode = "200", description = "The options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    Options options() {
        return service.options();
    }

    @Operation(summary = "Numbers at a glance", description = "Waiting requests, running elevations, keys, unreviewed break-glass use.")
    @ApiResponse(responseCode = "200", description = "The overview")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/overview")
    Overview overview() {
        return service.overview();
    }

    @Operation(summary = "Staff with how many hardware keys each has")
    @ApiResponse(responseCode = "200", description = "The staff")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/staff")
    StaffList staff() {
        return new StaffList(service.staff());
    }

    @Operation(summary = "Change a switch or a limit", description = "If-Match: the setting's version. Turning on keys, elevation "
            + "or the two-person rule has safety checks (own key; a second person). With keys required, needs a key session.")
    @ApiResponse(responseCode = "200", description = "All settings")
    @ApiResponse(responseCode = "400", description = "Field errors, PRIVILEGED_SETTING_RANGE")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, PRIVILEGED_MFA_REQUIRED")
    @ApiResponse(responseCode = "404", description = "PRIVILEGED_SETTING_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PRIVILEGED_WEBAUTHN_NOT_CONFIGURED, PRIVILEGED_MFA_NEEDS_OWN_KEY, PRIVILEGED_NEEDS_SECOND_PERSON, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/settings/{code}", consumes = MediaType.APPLICATION_JSON_VALUE)
    SettingList updateSetting(@PathVariable @Pattern(regexp = SETTING) String code,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @Valid @RequestBody SettingRequest r) {
        return new SettingList(service.updateSetting(code, Versions.fromIfMatch(ifMatch), r.value()));
    }

    @Operation(summary = "Actions that can be gated")
    @ApiResponse(responseCode = "200", description = "The actions")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/actions")
    ActionList actions() {
        return new ActionList(service.actions());
    }

    @Operation(summary = "Say which gates an action goes through", description = "If-Match: the action's version. Only a destructive action can need a second person.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors, PRIVILEGED_ACTION_NOT_DESTRUCTIVE")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, PRIVILEGED_MFA_REQUIRED")
    @ApiResponse(responseCode = "404", description = "PRIVILEGED_ACTION_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/actions/{code}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Action> updateAction(@PathVariable @Pattern(regexp = CODE) String code,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @Valid @RequestBody ActionRequest r) {
        Action a = service.updateAction(code, Versions.fromIfMatch(ifMatch), r.elevationRequired(), r.twoPerson());
        return versioned(HttpStatus.OK, a, a.version());
    }

    @Operation(summary = "Elevation requests", description = "Waiting ones first. Filter by status PENDING, APPROVED, DENIED, CANCELLED or REVOKED. At most 200.")
    @ApiResponse(responseCode = "200", description = "The requests")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/elevations")
    ElevationList elevations(@RequestParam(required = false) @Size(max = 10) String status) {
        return new ElevationList(service.elevations(status));
    }

    @Operation(summary = "Ask for just-in-time elevation", description = "For one gated action, a number of minutes, with a reason. "
            + "Someone else approves it; it ends by itself.")
    @ApiResponse(responseCode = "201", description = "Requested; ETag = version")
    @ApiResponse(responseCode = "400", description = "Field errors, PRIVILEGED_ACTION_NOT_FOUND, PRIVILEGED_MINUTES_INVALID, PRIVILEGED_REASON_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, PRIVILEGED_PERMISSION_MISSING")
    @ApiResponse(responseCode = "409", description = "PRIVILEGED_REQUEST_PENDING, PRIVILEGED_BREAK_GLASS_NO_REQUEST")
    @PostMapping(path = "/elevations", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Elevation> requestElevation(@Valid @RequestBody ElevationRequest r) {
        Elevation e = service.requestElevation(r.actionCode(), r.minutes(), r.reason());
        return versioned(HttpStatus.CREATED, e, e.version());
    }

    @Operation(summary = "Approve or refuse an elevation", description = "If-Match: the request's version. Never your own request; "
            + "you may grant fewer minutes than asked. Refusing needs a note.")
    @ApiResponse(responseCode = "200", description = "Decided; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors, PRIVILEGED_MINUTES_INVALID, PRIVILEGED_NOTE_REQUIRED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, PRIVILEGED_SELF_APPROVAL, PRIVILEGED_MFA_REQUIRED")
    @ApiResponse(responseCode = "404", description = "PRIVILEGED_REQUEST_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PRIVILEGED_REQUEST_CLOSED, PRIVILEGED_REQUEST_LAPSED, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/elevations/{id}/decision", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Elevation> decideElevation(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @Valid @RequestBody DecisionRequest r) {
        Elevation e = service.decideElevation(id, Versions.fromIfMatch(ifMatch), r.approve(), r.minutes(), r.note());
        return versioned(HttpStatus.OK, e, e.version());
    }

    @Operation(summary = "Withdraw your own waiting request", description = "If-Match: the request's version.")
    @ApiResponse(responseCode = "200", description = "Withdrawn")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PRIVILEGED_REQUEST_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PRIVILEGED_REQUEST_CLOSED, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/elevations/{id}/cancel")
    ResponseEntity<Elevation> cancelElevation(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        Elevation e = service.cancelElevation(id, Versions.fromIfMatch(ifMatch));
        return versioned(HttpStatus.OK, e, e.version());
    }

    @Operation(summary = "End a running elevation now", description = "If-Match: the request's version. Needs platform.privileged.approve.")
    @ApiResponse(responseCode = "200", description = "Ended")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, PRIVILEGED_MFA_REQUIRED")
    @ApiResponse(responseCode = "404", description = "PRIVILEGED_REQUEST_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PRIVILEGED_NOT_ACTIVE, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/elevations/{id}/revoke")
    ResponseEntity<Elevation> revokeElevation(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        Elevation e = service.revokeElevation(id, Versions.fromIfMatch(ifMatch));
        return versioned(HttpStatus.OK, e, e.version());
    }

    @Operation(summary = "Two-person requests", description = "Waiting ones first. Filter by status PENDING, APPROVED, DENIED, CANCELLED or USED. At most 200.")
    @ApiResponse(responseCode = "200", description = "The requests")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/approvals")
    ApprovalList approvals(@RequestParam(required = false) @Size(max = 10) String status) {
        return new ApprovalList(service.approvals(status));
    }

    @Operation(summary = "Ask a second person to approve a destructive action", description = "For one business. Once approved, "
            + "you can do the action once within the approval's validity.")
    @ApiResponse(responseCode = "201", description = "Requested; ETag = version")
    @ApiResponse(responseCode = "400", description = "Field errors, PRIVILEGED_ACTION_NOT_FOUND, PRIVILEGED_ACTION_NO_SECOND_PERSON, PRIVILEGED_REASON_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, PRIVILEGED_PERMISSION_MISSING")
    @ApiResponse(responseCode = "404", description = "PLATFORM_TENANT_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PRIVILEGED_REQUEST_PENDING")
    @PostMapping(path = "/approvals", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Approval> requestApproval(@Valid @RequestBody ApprovalRequest r) {
        Approval a = service.requestApproval(r.actionCode(), r.subjectId(), r.reason());
        return versioned(HttpStatus.CREATED, a, a.version());
    }

    @Operation(summary = "Approve or refuse a two-person request", description = "If-Match: the request's version. Never your own.")
    @ApiResponse(responseCode = "200", description = "Decided; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors, PRIVILEGED_NOTE_REQUIRED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, PRIVILEGED_SELF_APPROVAL, PRIVILEGED_MFA_REQUIRED")
    @ApiResponse(responseCode = "404", description = "PRIVILEGED_REQUEST_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PRIVILEGED_REQUEST_CLOSED, PRIVILEGED_REQUEST_LAPSED, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/approvals/{id}/decision", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Approval> decideApproval(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @Valid @RequestBody ApprovalDecision r) {
        Approval a = service.decideApproval(id, Versions.fromIfMatch(ifMatch), r.approve(), r.note());
        return versioned(HttpStatus.OK, a, a.version());
    }

    @Operation(summary = "Withdraw your own two-person request", description = "If-Match: the request's version.")
    @ApiResponse(responseCode = "200", description = "Withdrawn")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PRIVILEGED_REQUEST_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PRIVILEGED_REQUEST_CLOSED, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/approvals/{id}/cancel")
    ResponseEntity<Approval> cancelApproval(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        Approval a = service.cancelApproval(id, Versions.fromIfMatch(ifMatch));
        return versioned(HttpStatus.OK, a, a.version());
    }

    @Operation(summary = "Everyone's hardware keys", description = "No key material, only names and dates.")
    @ApiResponse(responseCode = "200", description = "The keys")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/keys")
    KeyList keys() {
        return new KeyList(service.allKeys().stream().map(PrivilegedAccessController::keyView).toList());
    }

    private static KeyView keyView(Key k) {
        return new KeyView(k.id(), k.userId(), k.staffName(), k.label(), k.createdAt(), k.lastUsedAt());
    }

    @Operation(summary = "Create a break-glass account", description = "A sealed emergency staff account: every right, no normal sign-in, "
            + "a long password to keep offline. Using it raises an alert.")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(responseCode = "400", description = "Field errors, PRIVILEGED_EMAIL_INVALID, PRIVILEGED_PASSWORD_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, PRIVILEGED_MFA_REQUIRED")
    @ApiResponse(responseCode = "409", description = "PRIVILEGED_EMAIL_TAKEN")
    @PostMapping(path = "/break-glass/accounts", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StaffRow> createAccount(@Valid @RequestBody AccountRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createBreakGlassAccount(r.email(), r.fullName(), r.password()));
    }

    @Operation(summary = "Switch a break-glass account on or off")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, PRIVILEGED_MFA_REQUIRED")
    @ApiResponse(responseCode = "404", description = "PRIVILEGED_ACCOUNT_NOT_FOUND")
    @PutMapping(path = "/break-glass/accounts/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    StaffRow setAccountActive(@PathVariable UUID id, @Valid @RequestBody ActiveRequest r) {
        return service.setBreakGlassActive(id, r.active());
    }

    @Operation(summary = "Break-glass log", description = "Unreviewed uses first, newest first. At most 200.")
    @ApiResponse(responseCode = "200", description = "The log")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/break-glass/events")
    EventList events() {
        return new EventList(service.breakGlassEvents());
    }

    @Operation(summary = "Review a break-glass use", description = "If-Match: the event's version. Not by the account that used it.")
    @ApiResponse(responseCode = "200", description = "Reviewed")
    @ApiResponse(responseCode = "400", description = "Field errors, PRIVILEGED_NOTE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, PRIVILEGED_SELF_APPROVAL, PRIVILEGED_MFA_REQUIRED")
    @ApiResponse(responseCode = "404", description = "PRIVILEGED_EVENT_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PRIVILEGED_ALREADY_REVIEWED, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/break-glass/events/{id}/review", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BreakGlassEvent> review(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @Valid @RequestBody ReviewRequest r) {
        BreakGlassEvent e = service.reviewBreakGlass(id, Versions.fromIfMatch(ifMatch), r.note());
        return versioned(HttpStatus.OK, e, e.version());
    }
}
