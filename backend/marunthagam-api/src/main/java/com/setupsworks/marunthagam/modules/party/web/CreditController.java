package com.setupsworks.marunthagam.modules.party.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.party.service.CreditOverrideRequestService;
import com.setupsworks.marunthagam.modules.party.service.CreditOverrideService;
import com.setupsworks.marunthagam.modules.party.service.CreditOverrideService.OverrideView;
import com.setupsworks.marunthagam.modules.party.service.CreditTermsService;
import com.setupsworks.marunthagam.modules.party.service.CreditTermsService.CreditTerms;
import com.setupsworks.marunthagam.modules.party.service.CreditTermsService.HistoryEntry;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Credit limit page, write side (PTY-07): change a customer's credit limit and days with a reason, read the history,
 * grant / list / revoke an override. The list itself is in reporting (it needs the outstanding). Permissions in the
 * services; tenant from the token only.
 */
@RestController
@RequestMapping(path = "/api/v1/credit/customers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Credit limit", description = "A customer's credit limit, credit days and overrides.")
class CreditController {

    private static final String LIMIT_MESSAGE = "Enter a credit limit with up to 2 decimals, or leave it empty.";

    @Schema(name = "CreditTermsRequest")
    record TermsRequest(
            @Size(max = 20) @Pattern(regexp = "^$|^\\d{1,12}(\\.\\d{1,2})?$", message = LIMIT_MESSAGE) String creditLimit,
            @Min(value = 0, message = "Enter credit days from 0 to 365.") Integer creditDays,
            @Min(1) @jakarta.validation.constraints.Max(1000) Integer maxOpenBills,
            @Min(1) @jakarta.validation.constraints.Max(3660) Integer maxBillAgeDays,
            @NotBlank(message = "Give a reason of 3 to 200 characters.")
            @Size(min = 3, max = 200, message = "Give a reason of 3 to 200 characters.") String reason) {
    }

    @Schema(name = "CreditOverrideRequest")
    record OverrideRequest(
            @NotBlank(message = "Enter the bill value you allow, above 0, with up to 2 decimals.") @Size(max = 20)
            @Pattern(regexp = "^\\d{1,12}(\\.\\d{1,2})?$", message = "Enter the bill value you allow, above 0, with up to 2 decimals.")
            String amount,
            @NotNull(message = "Choose a time in the future.") Instant validUntil,
            @NotBlank(message = "Give a reason of 3 to 200 characters.")
            @Size(min = 3, max = 200, message = "Give a reason of 3 to 200 characters.") String reason) {
    }

    private final CreditTermsService terms;
    private final CreditOverrideService overrides;
    private final CreditOverrideRequestService overrideRequests;

    CreditController(CreditTermsService terms, CreditOverrideService overrides, CreditOverrideRequestService overrideRequests) {
        this.terms = terms;
        this.overrides = overrides;
        this.overrideRequests = overrideRequests;
    }

    @Operation(operationId = "setCustomerCreditTerms", summary = "Set a customer's credit limit and credit days",
            description = "If-Match: the customer's version (the list row's). An empty creditLimit removes the limit. "
                    + "A reason is needed for every change; a save that changes nothing is a no-op. Audited.")
    @ApiResponse(responseCode = "200", description = "Saved (or nothing to change); ETag = the new version")
    @ApiResponse(responseCode = "400", description = "PARTY_CREDIT_LIMIT_INVALID, PARTY_CREDIT_DAYS_INVALID, PARTY_CREDIT_REASON_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND (also a supplier, a doctor or another tenant's customer)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PARTY_MERGED")
    @PutMapping(path = "/{id}/terms", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CreditTerms> setTerms(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody TermsRequest r) {
        CreditTerms saved = terms.setTerms(id, r.creditLimit(), r.creditDays(), r.maxOpenBills(),
                r.maxBillAgeDays(), r.reason(),
                Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(saved.version())).body(saved);
    }

    @Operation(operationId = "getCustomerCreditStanding", summary = "Where a customer stands against their credit rules",
            description = "For billing screens: outstanding, open bills, oldest bill age, average payment days and "
                    + "what would stop a credit bill. party.outstanding.view, sales.order.manage or sales.invoice.create.")
    @ApiResponse(responseCode = "200", description = "The standing")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND")
    @GetMapping("/{id}/standing")
    CreditOverrideService.Standing standing(@PathVariable UUID id) {
        return overrides.standing(id);
    }

    @Operation(operationId = "getCustomerCreditHistory", summary = "Who changed a customer's credit terms, and overrides",
            description = "The newest 50 entries from the audit log, newest first: limit and days changes with the "
                    + "reason, override granted, taken back and used.")
    @ApiResponse(responseCode = "200", description = "The entries")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND")
    @GetMapping("/{id}/history")
    List<HistoryEntry> history(@PathVariable UUID id) {
        return terms.history(id);
    }

    @Operation(operationId = "grantCustomerCreditOverride", summary = "Let one bill go above the credit limit",
            description = "A time-boxed permission for ONE bill of up to amount rupees. The customer must have a limit "
                    + "and no other override in force. validUntil is at most meno.credit.override-max-hours ahead of "
                    + "the server clock. It never lifts any rule but the credit limit.")
    @ApiResponse(responseCode = "201", description = "Granted")
    @ApiResponse(responseCode = "400", description = "PARTY_CREDIT_OVERRIDE_AMOUNT_INVALID, PARTY_CREDIT_OVERRIDE_UNTIL_INVALID, PARTY_CREDIT_REASON_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PARTY_CREDIT_OVERRIDE_EXISTS, PARTY_MERGED")
    @ApiResponse(responseCode = "422", description = "PARTY_CREDIT_NO_LIMIT")
    @PostMapping(path = "/{id}/overrides", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<OverrideView> grant(@PathVariable UUID id, @Valid @RequestBody OverrideRequest r) {
        OverrideView granted = overrides.grant(id, r.amount(), r.validUntil(), r.reason());
        return ResponseEntity.status(HttpStatus.CREATED).body(granted);
    }

    @Schema(name = "CreditOverrideAskRequest")
    record AskRequest(String amount, String note) {
    }

    @Operation(operationId = "askCustomerCreditOverride", summary = "Ask a manager to let one bill go above the credit limit",
            description = "Needs approval.credit.request. The request shows in the approval inbox; approving it there grants the override (PLT-19). One waiting request per customer.")
    @ApiResponse(responseCode = "201", description = "Asked; the request id")
    @ApiResponse(responseCode = "400", description = "PARTY_CREDIT_OVERRIDE_AMOUNT_INVALID, PARTY_CREDIT_REASON_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PARTY_CREDIT_OVERRIDE_REQUESTED, PARTY_MERGED")
    @PostMapping(path = "/{id}/override-requests", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CreditOverrideRequestService.Asked> ask(@PathVariable UUID id, @RequestBody AskRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(overrideRequests.ask(id, r.amount(), r.note()));
    }

    @Operation(operationId = "listCustomerCreditOverrides", summary = "A customer's overrides, newest first",
            description = "Includes used, revoked and expired ones. An override past its time shows EXPIRED.")
    @ApiResponse(responseCode = "200", description = "The overrides")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND")
    @GetMapping("/{id}/overrides")
    List<OverrideView> listOverrides(@PathVariable UUID id) {
        return overrides.list(id);
    }

    @Operation(operationId = "revokeCustomerCreditOverride", summary = "Take back an override that is still in force")
    @ApiResponse(responseCode = "200", description = "Revoked")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND, PARTY_CREDIT_OVERRIDE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PARTY_CREDIT_OVERRIDE_NOT_ACTIVE")
    @PostMapping("/{id}/overrides/{overrideId}/revoke")
    OverrideView revoke(@PathVariable UUID id, @PathVariable UUID overrideId) {
        return overrides.revoke(id, overrideId);
    }
}
