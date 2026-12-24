package com.setupsworks.marunthagam.modules.tenancy.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.tenancy.domain.SupportGrantee;
import com.setupsworks.marunthagam.modules.tenancy.domain.SupportScope;
import com.setupsworks.marunthagam.modules.tenancy.service.HelpService;
import com.setupsworks.marunthagam.modules.tenancy.service.HelpService.EventPage;
import com.setupsworks.marunthagam.modules.tenancy.service.HelpService.HelpView;
import com.setupsworks.marunthagam.modules.tenancy.service.HelpService.NewCall;
import com.setupsworks.marunthagam.modules.tenancy.service.HelpService.NewGrant;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Set-up help (AUT-14): call request and the owner's time-boxed support access consent. Tenant from the token only.
 * Reads need {@code tenancy.help.view}, writes {@code tenancy.help.manage} (both OWNER only by default; checked in the
 * service). Every command answers with the whole help state. This API only RECORDS consent: nothing here lets anyone
 * read or change the business's data.
 */
@RestController
@Validated
@RequestMapping(path = "/api/v1/onboarding/help", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Set-up help", description = "Ask for a set-up call and give or stop time-boxed support access. "
        + "Consent record only: no support tool reads data with it yet. Chat is a configured link.")
class HelpController {

    private final HelpService help;

    HelpController(HelpService help) {
        this.help = help;
    }

    @Schema(name = "HelpCallRequestBody")
    record CallRequestBody(
            @NotNull LocalDate preferredDate,
            @NotBlank @Pattern(regexp = "[A-Z][A-Z0-9_]{0,29}") String window,
            @NotBlank @Pattern(regexp = "[6-9][0-9]{9}", message = "must be 10 digits starting with 6-9") String phone,
            @Size(max = 30) @Pattern(regexp = "|[A-Z][A-Z0-9_]{0,29}") String language,
            @Size(max = 300) @Pattern(regexp = "[^\\p{Cntrl}]*", message = "must not contain control characters") String note) {
    }

    @Schema(name = "HelpSupportAccessBody")
    record SupportAccessBody(
            @NotNull SupportScope scope,
            @NotNull SupportGrantee grantedToKind,
            @NotNull @Min(1) @Max(720) Integer hours,
            @Size(max = 200) @Pattern(regexp = "[^\\p{Cntrl}]*", message = "must not contain control characters") String note) {
    }

    @Operation(operationId = "getSetUpHelp", summary = "Set-up help: call request, support access, what support did",
            description = "The open call request, the grant in force (derived from the database clock), the grant "
                    + "history, the newest support activity (page one), the sign-up partner code (null when none) "
                    + "and the limits the form needs. chat is available only when a chat link is configured.")
    @ApiResponse(responseCode = "200", description = "Whole state")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    HelpView getSetUpHelp() {
        return help.get();
    }

    @Operation(operationId = "listSupportEvents", summary = "What support did (page envelope, newest first)",
            description = "Written only by future Marunthagam support tools; empty today.")
    @ApiResponse(responseCode = "200", description = "One page of events")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/support-events")
    EventPage listSupportEvents(@RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return help.events(page, size);
    }

    @Operation(operationId = "requestSetUpCall", summary = "Ask for a set-up call",
            description = "One open request per business. Marunthagam staff handling requests is not built yet. Send an "
                    + "optional Idempotency-Key (UUID); a repeat is refused with 409 while the first is open.")
    @ApiResponse(responseCode = "201", description = "Requested; whole state")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED, TENANCY_HELP_CALL_DATE_INVALID, "
            + "TENANCY_HELP_CALL_WINDOW_INVALID, TENANCY_OPTION_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "TENANCY_HELP_CALL_ALREADY_OPEN")
    @PostMapping(path = "/call-requests", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<HelpView> requestSetUpCall(@Valid @RequestBody CallRequestBody r,
            @Parameter(description = "Client-generated UUID; optional") @RequestHeader(name = "Idempotency-Key",
                    required = false) UUID idempotencyKey) {
        String note = blankToNull(r.note());
        String language = blankToNull(r.language());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(help.requestCall(new NewCall(r.preferredDate(), r.window(), "+91" + r.phone(), language, note)));
    }

    @Operation(operationId = "cancelSetUpCall", summary = "Cancel the open call request", description = "If-Match: its version.")
    @ApiResponse(responseCode = "200", description = "Cancelled; whole state")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TENANCY_HELP_CALL_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "TENANCY_HELP_CALL_NOT_OPEN, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/call-requests/{id}/cancel")
    HelpView cancelSetUpCall(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return help.cancelCall(id, Versions.fromIfMatch(ifMatch));
    }

    @Operation(operationId = "grantSupportAccess", summary = "Give time-boxed support access (consent only)",
            description = "scope VIEW or ASSIST and grantedToKind SUPPORT or PARTNER are both required (nothing is "
                    + "chosen for the owner). hours between the configured minimum and maximum. The grant starts now "
                    + "and ends hours later by the server's clock; it can only be stopped, never changed. One active "
                    + "grant per business. It records consent only: nothing can read or change data with it yet. "
                    + "Send an optional Idempotency-Key (UUID); a repeat is refused with 409 while the first is active.")
    @ApiResponse(responseCode = "201", description = "Granted; whole state")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED, TENANCY_SUPPORT_ACCESS_HOURS_INVALID, "
            + "TENANCY_SUPPORT_ACCESS_NO_PARTNER")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "TENANCY_SUPPORT_ACCESS_ALREADY_ACTIVE")
    @PostMapping(path = "/support-access", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<HelpView> grantSupportAccess(@Valid @RequestBody SupportAccessBody r,
            @Parameter(description = "Client-generated UUID; optional") @RequestHeader(name = "Idempotency-Key",
                    required = false) UUID idempotencyKey) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                help.grantAccess(new NewGrant(r.scope(), r.grantedToKind(), r.hours(), blankToNull(r.note()))));
    }

    @Operation(operationId = "revokeSupportAccess", summary = "Stop support access now (final)",
            description = "If-Match: its version. Only a grant that is active right now; an ended one answers 409.")
    @ApiResponse(responseCode = "200", description = "Stopped; whole state")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TENANCY_SUPPORT_ACCESS_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "TENANCY_SUPPORT_ACCESS_NOT_ACTIVE, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/support-access/{id}/revoke")
    HelpView revokeSupportAccess(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return help.revokeAccess(id, Versions.fromIfMatch(ifMatch));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
