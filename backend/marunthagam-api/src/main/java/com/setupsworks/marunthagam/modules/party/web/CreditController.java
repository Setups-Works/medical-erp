package com.setupsworks.marunthagam.modules.party.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.party.dto.request.CreditOverrideAskRequest;
import com.setupsworks.marunthagam.modules.party.dto.request.CreditOverrideRequest;
import com.setupsworks.marunthagam.modules.party.dto.request.CreditTermsRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.CreditHistoryResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CreditOverrideAskResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CreditOverrideResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CreditStandingResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CreditTermsResponse;
import com.setupsworks.marunthagam.modules.party.service.CreditOverrideRequestService;
import com.setupsworks.marunthagam.modules.party.service.CreditOverrideService;
import com.setupsworks.marunthagam.modules.party.service.CreditTermsService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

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
 * grant / list / revoke an override. The list itself is in reporting (it needs the outstanding). Permissions are
 * checked here; tenant from the token only.
 */
@RestController
@RequestMapping(path = "/api/v1/credit/customers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Credit limit", description = "A customer's credit limit, credit days and overrides.")
class CreditController {

    private static final String VIEW = "party.outstanding.view";
    private static final String GRANT = "credit.override.grant";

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
    @RequiresPermission("party.credit.manage")
    ResponseEntity<CreditTermsResponse> setTerms(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CreditTermsRequest r) {
        CreditTermsResponse saved = terms.setTerms(id, r, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(saved.version())).body(saved);
    }

    @Operation(operationId = "getCustomerCreditStanding", summary = "Where a customer stands against their credit rules",
            description = "For billing screens: outstanding, open bills, oldest bill age, average payment days and "
                    + "what would stop a credit bill. party.outstanding.view, sales.order.manage or sales.invoice.create.")
    @ApiResponse(responseCode = "200", description = "The standing")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND")
    @GetMapping("/{id}/standing")
    @RequiresPermission({ VIEW, "sales.order.manage", "sales.invoice.create" })
    CreditStandingResponse standing(@PathVariable UUID id) {
        return overrides.standing(id);
    }

    @Operation(operationId = "getCustomerCreditHistory", summary = "Who changed a customer's credit terms, and overrides",
            description = "The newest 50 entries from the audit log, newest first: limit and days changes with the "
                    + "reason, override granted, taken back and used.")
    @ApiResponse(responseCode = "200", description = "The entries")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND")
    @GetMapping("/{id}/history")
    @RequiresPermission(VIEW)
    List<CreditHistoryResponse> history(@PathVariable UUID id) {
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
    @RequiresPermission(GRANT)
    ResponseEntity<CreditOverrideResponse> grant(@PathVariable UUID id, @Valid @RequestBody CreditOverrideRequest r) {
        CreditOverrideResponse granted = overrides.grant(id, r.amount(), r.validUntil(), r.reason());
        return ResponseEntity.status(HttpStatus.CREATED).body(granted);
    }

    @Operation(operationId = "askCustomerCreditOverride", summary = "Ask a manager to let one bill go above the credit limit",
            description = "Needs approval.credit.request. The request shows in the approval inbox; approving it there grants the override (PLT-19). One waiting request per customer.")
    @ApiResponse(responseCode = "201", description = "Asked; the request id")
    @ApiResponse(responseCode = "400", description = "PARTY_CREDIT_OVERRIDE_AMOUNT_INVALID, PARTY_CREDIT_REASON_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PARTY_CREDIT_OVERRIDE_REQUESTED, PARTY_MERGED")
    @PostMapping(path = "/{id}/override-requests", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission("approval.credit.request")
    ResponseEntity<CreditOverrideAskResponse> ask(@PathVariable UUID id, @RequestBody CreditOverrideAskRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(overrideRequests.ask(id, r));
    }

    @Operation(operationId = "listCustomerCreditOverrides", summary = "A customer's overrides, newest first",
            description = "Includes used, revoked and expired ones. An override past its time shows EXPIRED.")
    @ApiResponse(responseCode = "200", description = "The overrides")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND")
    @GetMapping("/{id}/overrides")
    @RequiresPermission(VIEW)
    List<CreditOverrideResponse> listOverrides(@PathVariable UUID id) {
        return overrides.list(id);
    }

    @Operation(operationId = "revokeCustomerCreditOverride", summary = "Take back an override that is still in force")
    @ApiResponse(responseCode = "200", description = "Revoked")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND, PARTY_CREDIT_OVERRIDE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PARTY_CREDIT_OVERRIDE_NOT_ACTIVE")
    @PostMapping("/{id}/overrides/{overrideId}/revoke")
    @RequiresPermission(GRANT)
    CreditOverrideResponse revoke(@PathVariable UUID id, @PathVariable UUID overrideId) {
        return overrides.revoke(id, overrideId);
    }
}
