package com.setupsworks.marunthagam.modules.returns.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaimRules;
import com.setupsworks.marunthagam.modules.returns.service.SupplierClaimService;
import com.setupsworks.marunthagam.modules.returns.service.SupplierClaimService.Created;
import com.setupsworks.marunthagam.modules.returns.service.SupplierClaimService.SupplierClaimDetail;
import com.setupsworks.marunthagam.modules.returns.service.SupplierClaimService.SupplierClaimOptions;
import com.setupsworks.marunthagam.modules.returns.service.SupplierClaimService.SupplierClaimPage;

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
 * Supplier claims (RET-04, /purchase/claims). Thin: validates the request, calls the service, maps nothing (the service
 * returns the response records). Permissions are checked in the service; the tenant comes from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/supplier-claims", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Supplier claims", description = "Expiry and breakage claims raised on a supplier for a list of batches, "
        + "tracked until the supplier's credit note arrives. A claim is a record: it takes no stock out and posts no "
        + "voucher. Status: OPEN, SUBMITTED, SETTLED, REJECTED, CANCELLED. Quantities are decimal text with 3 "
        + "decimals, money decimal text with 4.")
class SupplierClaimController {

    private final SupplierClaimService service;

    SupplierClaimController(SupplierClaimService service) {
        this.service = service;
    }

    @Operation(summary = "Supplier claims (page envelope)",
            description = "Claims of every branch of the tenant, newest first. Filters (all optional): status, "
                    + "claimType, supplierId, branchId, q (claim number, credit note number or supplier name, 2+ "
                    + "characters), from / to (claim date, inclusive). Needs returns.claim.view.")
    @ApiResponse(responseCode = "200", description = "One page of claims")
    @ApiResponse(responseCode = "400", description = "RETURNS_SEARCH_TOO_SHORT, RETURNS_STATUS_INVALID, "
            + "RETURNS_CLAIM_TYPE_INVALID, RETURNS_DATE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    SupplierClaimPage list(@RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) @Size(max = 30) String claimType,
            @RequestParam(required = false) UUID supplierId, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.list(new SupplierClaimService.Filters(status, supplierId, branchId, claimType, q, from, to),
                page, size);
    }

    @Operation(summary = "What the raise-a-claim screen needs",
            description = "The branches the signed-in person may raise a claim from, the claim types, the limits and "
                    + "the statuses. Needs returns.claim.manage.")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    SupplierClaimOptions options() {
        return service.options();
    }

    @Operation(summary = "One supplier claim with its batches",
            description = "ETag = the version; send it back in If-Match to change the claim. Each line says whether "
                    + "its expiry date was already past on the claim date (expired). Needs returns.claim.view.")
    @ApiResponse(responseCode = "200", description = "The claim")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_CLAIM_NOT_FOUND (also another tenant's claim)")
    @GetMapping("/{id}")
    ResponseEntity<SupplierClaimDetail> get(@PathVariable UUID id) {
        SupplierClaimDetail claim = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(claim.version())).body(claim);
    }

    @Operation(summary = "Raise a supplier claim (status OPEN)",
            description = "Needs returns.claim.manage. Takes the next number of the branch's Supplier claim series "
                    + "for the financial year of today, in the same transaction. The claim date is today. branchId "
                    + "may be left out when the person works at one branch only. claimType is one of the types from "
                    + "/options. Per line: batchNo (1 to 30 characters), expiryDate, qty (above 0) and rate (above "
                    + "0, per unit). The line amount is qty x rate and the total is their sum. Nothing leaves stock. "
                    + "Send an Idempotency-Key (UUID): repeating the request with the same key returns the same claim "
                    + "(200) instead of a second one.")
    @ApiResponse(responseCode = "201", description = "Created; Location and ETag set")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier create with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "Field errors, RETURNS_CLAIM_TYPE_INVALID, "
            + "RETURNS_CLAIM_LINES_REQUIRED, RETURNS_CLAIM_TOO_MANY_LINES, RETURNS_CLAIM_QTY_INVALID, "
            + "RETURNS_CLAIM_RATE_INVALID, RETURNS_CLAIM_BATCH_INVALID, RETURNS_CLAIM_EXPIRY_REQUIRED, "
            + "RETURNS_CLAIM_NOTES_INVALID, RETURNS_CLAIM_BRANCH_REQUIRED, RETURNS_CLAIM_BRANCH_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND, RETURNS_CLAIM_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "TENANCY_NUMBER_SERIES_MISSING (no Supplier claim series for the "
            + "branch and year), TENANCY_NUMBER_SERIES_INACTIVE, TENANCY_NUMBER_SERIES_EXHAUSTED")
    @ApiResponse(responseCode = "422", description = "RETURNS_CLAIM_SUPPLIER_INACTIVE, RETURNS_CLAIM_ITEM_INACTIVE, "
            + "RETURNS_CLAIM_DUPLICATE_BATCH, RETURNS_CLAIM_NO_BRANCH, RETURNS_CLAIM_NO_FINANCIAL_YEAR, "
            + "COMMON_IDEMPOTENCY_MISMATCH")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SupplierClaimDetail> create(@Valid @RequestBody SupplierClaimCreateRequest r,
            @Parameter(description = "Client-generated UUID; repeat it when retrying the same create")
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        Created created = service.create(content(r),
                idempotencyKey);
        SupplierClaimDetail claim = created.claim();
        ResponseEntity.BodyBuilder res = created.replayed() ? ResponseEntity.ok()
                : ResponseEntity.status(HttpStatus.CREATED);
        return res.location(URI.create("/api/v1/supplier-claims/" + claim.id()))
                .header(HttpHeaders.ETAG, Versions.etag(claim.version())).body(claim);
    }

    @Operation(summary = "Change an open claim",
            description = "Only while OPEN. The supplier, the type, the notes and the lines are replaced by the request; "
                    + "the number, the claim date and the branch stay (branchId is not read). Same checks as raising "
                    + "it. If-Match = the version. Needs returns.claim.manage.")
    @ApiResponse(responseCode = "200", description = "Changed; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors and RETURNS_CLAIM_* as when raising a claim")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "The claim, the supplier or a medicine does not exist")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, RETURNS_CLAIM_NOT_EDITABLE")
    @ApiResponse(responseCode = "422", description = "Business rules as when raising a claim")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SupplierClaimDetail> update(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody SupplierClaimCreateRequest r) {
        return ok(service.update(id, content(r), ifMatch));
    }

    private static SupplierClaimService.NewClaim content(SupplierClaimCreateRequest r) {
        return new SupplierClaimService.NewClaim(r.supplierId(), r.branchId(),
                r.claimType(), r.notes(),
                r.lines().stream().map(l -> new SupplierClaimService.NewLine(l.itemId(), l.batchNo(), l.expiryDate(),
                        l.qty(), l.rate(), l.notes())).toList());
    }

    @Operation(summary = "Mark a claim as sent to the supplier",
            description = "OPEN to SUBMITTED. If-Match = the version. Needs returns.claim.manage.")
    @ApiResponse(responseCode = "200", description = "Submitted; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_CLAIM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, RETURNS_CLAIM_NOT_SUBMITTABLE")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/{id}/submit")
    ResponseEntity<SupplierClaimDetail> submit(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.submit(id, ifMatch));
    }

    @Operation(summary = "Record the supplier's credit note",
            description = "SUBMITTED to SETTLED. creditNoteNo (1 to 40 characters), creditNoteDate (not after today, "
                    + "not before the claim date) and creditAmount (above 0; may differ from the amount claimed). "
                    + "If-Match = the version. Needs returns.claim.manage.")
    @ApiResponse(responseCode = "200", description = "Settled; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "RETURNS_CLAIM_CREDIT_NO_INVALID, "
            + "RETURNS_CLAIM_CREDIT_DATE_INVALID, RETURNS_CLAIM_CREDIT_AMOUNT_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_CLAIM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, RETURNS_CLAIM_NOT_ANSWERABLE")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/settle", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SupplierClaimDetail> settle(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody SupplierClaimSettleRequest r) {
        return ok(service.settle(id, r.creditNoteNo(), r.creditNoteDate(), r.creditAmount(), ifMatch));
    }

    @Operation(summary = "Record that the supplier refused the claim",
            description = "SUBMITTED to REJECTED with a reason (1 to 200 characters). If-Match = the version. Needs "
                    + "returns.claim.manage.")
    @ApiResponse(responseCode = "200", description = "Rejected; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "RETURNS_CLAIM_REASON_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_CLAIM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, RETURNS_CLAIM_NOT_ANSWERABLE")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/reject", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SupplierClaimDetail> reject(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody SupplierClaimReasonRequest r) {
        return ok(service.reject(id, r.reason(), ifMatch));
    }

    @Operation(summary = "Cancel a claim that was not sent",
            description = "OPEN to CANCELLED with a reason (1 to 200 characters). If-Match = the version. The claim "
                    + "stays on record and can't be changed again. Needs returns.claim.manage.")
    @ApiResponse(responseCode = "200", description = "Cancelled; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "RETURNS_CLAIM_REASON_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_CLAIM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, RETURNS_CLAIM_NOT_CANCELLABLE")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SupplierClaimDetail> cancel(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody SupplierClaimReasonRequest r) {
        return ok(service.cancel(id, r.reason(), ifMatch));
    }

    private static ResponseEntity<SupplierClaimDetail> ok(SupplierClaimDetail claim) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(claim.version())).body(claim);
    }

    /** Limits follow supplier_claim (V202612081000); the number of lines is configuration, checked in the service. */
    @Schema(name = "SupplierClaimCreateRequest")
    record SupplierClaimCreateRequest(
            @NotNull UUID supplierId,
            @Schema(description = "Leave out when you work at one branch only") UUID branchId,
            @NotNull @Size(min = 1, max = 30) @Schema(description = "A code from the claim types in /options, e.g. EXPIRY")
            String claimType,
            @Size(max = SupplierClaimRules.NOTES_MAX) String notes,
            @NotEmpty @Valid List<SupplierClaimLineRequest> lines) {
    }

    @Schema(name = "SupplierClaimLineRequest")
    record SupplierClaimLineRequest(
            @NotNull UUID itemId,
            @NotNull @Size(min = 1, max = SupplierClaimRules.BATCH_NO_MAX) String batchNo,
            @NotNull @Schema(description = "Any date; an expiry claim is usually for a date already past") LocalDate expiryDate,
            @NotNull @Pattern(regexp = SupplierClaimRules.QTY_PATTERN, message = SupplierClaimRules.QTY_MESSAGE)
            @Schema(description = "Above 0, decimal text, e.g. \"10\" or \"2.5\"") String qty,
            @NotNull @Pattern(regexp = SupplierClaimRules.RATE_PATTERN, message = SupplierClaimRules.RATE_MESSAGE)
            @Schema(description = "Rate claimed per unit, above 0, decimal text, e.g. \"98.5\"") String rate,
            @Size(max = SupplierClaimRules.LINE_NOTES_MAX) String notes) {
    }

    @Schema(name = "SupplierClaimSettleRequest")
    record SupplierClaimSettleRequest(
            @NotNull @Size(min = 1, max = SupplierClaimRules.CREDIT_NOTE_NO_MAX) String creditNoteNo,
            @NotNull @Schema(description = "Not after today, not before the claim date") LocalDate creditNoteDate,
            @NotNull @Pattern(regexp = SupplierClaimRules.AMOUNT_PATTERN, message = SupplierClaimRules.AMOUNT_MESSAGE)
            @Schema(description = "Above 0, decimal text; may differ from the amount claimed") String creditAmount) {
    }

    @Schema(name = "SupplierClaimReasonRequest")
    record SupplierClaimReasonRequest(
            @NotNull @Size(min = 1, max = SupplierClaimRules.REASON_MAX) String reason) {
    }
}
