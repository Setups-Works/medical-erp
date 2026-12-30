package com.setupsworks.marunthagam.modules.returns.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.returns.domain.CustomerClaimRules;
import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaimRules;
import com.setupsworks.marunthagam.modules.returns.service.CustomerClaimService;
import com.setupsworks.marunthagam.modules.returns.service.CustomerClaimService.Created;
import com.setupsworks.marunthagam.modules.returns.service.CustomerClaimService.CustomerClaimDetail;
import com.setupsworks.marunthagam.modules.returns.service.CustomerClaimService.CustomerClaimOptions;
import com.setupsworks.marunthagam.modules.returns.service.CustomerClaimService.CustomerClaimPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Customer (retailer) claims (WHS-13, /purchase/claims and /wholesale/claims). Thin: validates the request, calls the
 * service, maps nothing (the service returns the response records). Permissions are checked in the service; the tenant
 * comes from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/customer-claims", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Customer claims", description = "Claims a customer or retailer makes for short supply, damaged goods or a "
        + "rate difference, tracked until they are resolved by a credit note. A claim is a record: it moves no stock "
        + "and posts no credit note. Status: OPEN, RESOLVED, REJECTED, CANCELLED. Quantities are decimal text with 3 "
        + "decimals, money decimal text with 4.")
class CustomerClaimController {

    private final CustomerClaimService service;

    CustomerClaimController(CustomerClaimService service) {
        this.service = service;
    }

    @Operation(summary = "Customer claims (page envelope)",
            description = "Claims of every branch of the tenant, newest first. Filters (all optional): status, "
                    + "claimType, customerId, branchId, q (claim number, credit note number, bill number or customer "
                    + "name, 2+ characters), from / to (claim date, inclusive). Needs returns.customerclaim.view.")
    @ApiResponse(responseCode = "200", description = "One page of claims")
    @ApiResponse(responseCode = "400", description = "RETURNS_SEARCH_TOO_SHORT, RETURNS_STATUS_INVALID, "
            + "RETURNS_CLAIM_TYPE_INVALID, RETURNS_DATE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    CustomerClaimPage list(@RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) @Size(max = 30) String claimType,
            @RequestParam(required = false) UUID customerId, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.list(new CustomerClaimService.Filters(status, customerId, branchId, claimType, q, from, to),
                page, size);
    }

    @Operation(summary = "What the record-a-claim screen needs",
            description = "The branches the signed-in person may record a claim at, the claim types, the limits and "
                    + "the statuses. Needs returns.customerclaim.manage.")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    CustomerClaimOptions options() {
        return service.options();
    }

    @Operation(summary = "One customer claim with its lines",
            description = "ETag = the version; send it back in If-Match to change the claim. Needs "
                    + "returns.customerclaim.view.")
    @ApiResponse(responseCode = "200", description = "The claim")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_CUSTOMER_CLAIM_NOT_FOUND (also another tenant's claim)")
    @GetMapping("/{id}")
    ResponseEntity<CustomerClaimDetail> get(@PathVariable UUID id) {
        CustomerClaimDetail claim = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(claim.version())).body(claim);
    }

    @Operation(summary = "Record a customer claim (status OPEN)",
            description = "Needs returns.customerclaim.manage. Takes the next number of the branch's Customer claim "
                    + "series for the financial year of today, in the same transaction. The claim date is today. "
                    + "branchId may be left out when the person works at one branch only. claimType is one of the "
                    + "types from /options. Per line: qty (above 0), rate (the amount to credit per unit, above 0) "
                    + "and an optional batchNo. The line amount is qty x rate and the total is their sum. Nothing "
                    + "moves in stock. Send an Idempotency-Key (UUID): repeating the request with the same key "
                    + "returns the same claim (200) instead of a second one.")
    @ApiResponse(responseCode = "201", description = "Created; Location and ETag set")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier create with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "Field errors, RETURNS_CLAIM_TYPE_INVALID, "
            + "RETURNS_CLAIM_LINES_REQUIRED, RETURNS_CLAIM_TOO_MANY_LINES, RETURNS_CLAIM_QTY_INVALID, "
            + "RETURNS_CLAIM_RATE_INVALID, RETURNS_CLAIM_BATCH_INVALID, RETURNS_CLAIM_NOTES_INVALID, "
            + "RETURNS_CUSTOMER_CLAIM_INVOICE_REF_INVALID, RETURNS_CLAIM_BRANCH_REQUIRED, RETURNS_CLAIM_BRANCH_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND, RETURNS_CLAIM_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "TENANCY_NUMBER_SERIES_MISSING (no Customer claim series for the "
            + "branch and year), TENANCY_NUMBER_SERIES_INACTIVE, TENANCY_NUMBER_SERIES_EXHAUSTED")
    @ApiResponse(responseCode = "422", description = "RETURNS_CUSTOMER_CLAIM_CUSTOMER_INACTIVE, "
            + "RETURNS_CLAIM_ITEM_INACTIVE, RETURNS_CLAIM_DUPLICATE_BATCH, RETURNS_CLAIM_NO_BRANCH, "
            + "RETURNS_CLAIM_NO_FINANCIAL_YEAR, COMMON_IDEMPOTENCY_MISMATCH")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CustomerClaimDetail> create(@Valid @RequestBody CustomerClaimCreateRequest r,
            @Parameter(description = "Client-generated UUID; repeat it when retrying the same create")
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        Created created = service.create(content(r),
                idempotencyKey);
        CustomerClaimDetail claim = created.claim();
        ResponseEntity.BodyBuilder res = created.replayed() ? ResponseEntity.ok()
                : ResponseEntity.status(HttpStatus.CREATED);
        return res.location(URI.create("/api/v1/customer-claims/" + claim.id()))
                .header(HttpHeaders.ETAG, Versions.etag(claim.version())).body(claim);
    }

    @Operation(summary = "Change an open claim",
            description = "Only while OPEN. The customer, the type, the notes and the lines are replaced by the request; "
                    + "the number, the claim date and the branch stay (branchId is not read). Same checks as raising "
                    + "it. If-Match = the version. Needs returns.customerclaim.manage.")
    @ApiResponse(responseCode = "200", description = "Changed; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors and RETURNS_CLAIM_* as when raising a claim")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "The claim, the customer or a medicine does not exist")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, RETURNS_CUSTOMER_CLAIM_NOT_OPEN")
    @ApiResponse(responseCode = "422", description = "Business rules as when raising a claim")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CustomerClaimDetail> update(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CustomerClaimCreateRequest r) {
        return ok(service.update(id, content(r), ifMatch));
    }

    private static CustomerClaimService.NewClaim content(CustomerClaimCreateRequest r) {
        return new CustomerClaimService.NewClaim(r.customerId(), r.branchId(),
                r.claimType(), r.invoiceRef(), r.invoiceDate(), r.notes(),
                r.lines().stream().map(l -> new CustomerClaimService.NewLine(l.itemId(), l.batchNo(), l.expiryDate(),
                        l.qty(), l.rate(), l.notes())).toList());
    }

    @Operation(summary = "Resolve a claim with a credit note",
            description = "OPEN to RESOLVED. creditNoteNo (1 to 40 characters), creditNoteDate (not after today, not "
                    + "before the claim date) and creditAmount (above 0; may differ from the amount claimed). "
                    + "If-Match = the version. Needs returns.customerclaim.manage.")
    @ApiResponse(responseCode = "200", description = "Resolved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "RETURNS_CLAIM_CREDIT_NO_INVALID, "
            + "RETURNS_CLAIM_CREDIT_DATE_INVALID, RETURNS_CLAIM_CREDIT_AMOUNT_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_CUSTOMER_CLAIM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, RETURNS_CUSTOMER_CLAIM_NOT_OPEN")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/resolve", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CustomerClaimDetail> resolve(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CustomerClaimResolveRequest r) {
        return ok(service.resolve(id, r.creditNoteNo(), r.creditNoteDate(), r.creditAmount(), ifMatch));
    }

    @Operation(summary = "Refuse a claim",
            description = "OPEN to REJECTED with a reason (1 to 200 characters). If-Match = the version. Needs "
                    + "returns.customerclaim.manage.")
    @ApiResponse(responseCode = "200", description = "Rejected; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "RETURNS_CLAIM_REASON_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_CUSTOMER_CLAIM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, RETURNS_CUSTOMER_CLAIM_NOT_OPEN")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/reject", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CustomerClaimDetail> reject(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CustomerClaimReasonRequest r) {
        return ok(service.reject(id, r.reason(), ifMatch));
    }

    @Operation(summary = "Cancel a claim recorded by mistake",
            description = "OPEN to CANCELLED with a reason (1 to 200 characters). If-Match = the version. The claim "
                    + "stays on record and can't be changed again. Needs returns.customerclaim.manage.")
    @ApiResponse(responseCode = "200", description = "Cancelled; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "RETURNS_CLAIM_REASON_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_CUSTOMER_CLAIM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, RETURNS_CUSTOMER_CLAIM_NOT_OPEN")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CustomerClaimDetail> cancel(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CustomerClaimReasonRequest r) {
        return ok(service.cancel(id, r.reason(), ifMatch));
    }

    private static ResponseEntity<CustomerClaimDetail> ok(CustomerClaimDetail claim) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(claim.version())).body(claim);
    }

    /** Limits follow customer_claim (V202612191400); the number of lines is configuration, checked in the service. */
    @Schema(name = "CustomerClaimCreateRequest")
    record CustomerClaimCreateRequest(
            @NotNull UUID customerId,
            @Schema(description = "Leave out when you work at one branch only") UUID branchId,
            @NotNull @Size(min = 1, max = 30) @Schema(description = "A code from the claim types in /options, e.g. SHORT_SUPPLY")
            String claimType,
            @Size(max = CustomerClaimRules.INVOICE_REF_MAX) @Schema(description = "The customer's bill the claim is about") String invoiceRef,
            @Schema(description = "The date on the customer's bill; required for a breakage return, never after today") java.time.LocalDate invoiceDate,
            @Size(max = SupplierClaimRules.NOTES_MAX) String notes,
            @NotEmpty @Valid List<CustomerClaimLineRequest> lines) {
    }

    @Schema(name = "CustomerClaimLineRequest")
    record CustomerClaimLineRequest(
            @NotNull UUID itemId,
            @Size(max = CustomerClaimRules.BATCH_NO_MAX) @Schema(description = "Optional: a short supply or a rate difference may not be about one batch") String batchNo,
            @Schema(description = "The batch's expiry date; required on an expiry return") java.time.LocalDate expiryDate,
            @NotNull @Pattern(regexp = SupplierClaimRules.QTY_PATTERN, message = SupplierClaimRules.QTY_MESSAGE)
            @Schema(description = "Above 0, decimal text, e.g. \"10\" or \"2.5\"") String qty,
            @NotNull @Pattern(regexp = SupplierClaimRules.RATE_PATTERN, message = SupplierClaimRules.RATE_MESSAGE)
            @Schema(description = "Amount to credit per unit, above 0, decimal text, e.g. \"98.5\"") String rate,
            @Size(max = SupplierClaimRules.LINE_NOTES_MAX) String notes) {
    }

    @Schema(name = "CustomerClaimResolveRequest")
    record CustomerClaimResolveRequest(
            @NotNull @Size(min = 1, max = SupplierClaimRules.CREDIT_NOTE_NO_MAX) String creditNoteNo,
            @NotNull @Schema(description = "Not after today, not before the claim date") LocalDate creditNoteDate,
            @NotNull @Pattern(regexp = SupplierClaimRules.AMOUNT_PATTERN, message = SupplierClaimRules.AMOUNT_MESSAGE)
            @Schema(description = "Above 0, decimal text; may differ from the amount claimed") String creditAmount) {
    }

    @Schema(name = "CustomerClaimReasonRequest")
    record CustomerClaimReasonRequest(
            @NotNull @Size(min = 1, max = SupplierClaimRules.REASON_MAX) String reason) {
    }
}
