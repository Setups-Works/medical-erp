package com.setupsworks.marunthagam.modules.inventory.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.inventory.domain.AdjustmentStatus;
import com.setupsworks.marunthagam.modules.inventory.service.StockAdjustmentService;
import com.setupsworks.marunthagam.modules.inventory.service.StockAdjustmentService.AdjustmentPage;
import com.setupsworks.marunthagam.modules.inventory.service.StockAdjustmentService.AdjustmentView;
import com.setupsworks.marunthagam.modules.inventory.service.StockAdjustmentService.Created;
import com.setupsworks.marunthagam.modules.inventory.service.StockAdjustmentService.NewAdjustment;
import com.setupsworks.marunthagam.modules.inventory.service.StockAdjustmentService.NewAdjustmentLine;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Stock adjustment (/inventory/adjustments, INV-07). Permissions are checked in the service; tenant from the token. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/stock-adjustments", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock adjustments", description = "Record, approve, reject and cancel manual stock changes.")
class StockAdjustmentController {

    private static final String NO_CONTROL = "[^\\p{Cntrl}]*";
    private static final String KEY = "[A-Za-z0-9._:-]{8,64}";
    private static final String REASON = "[A-Z0-9_]{1,20}";
    /** Signed decimal text: up to 14 digits and 4 decimals, as the numeric(18,4) column holds. */
    private static final String QTY = "-?[0-9]{1,14}(\\.[0-9]{1,4})?";

    private final StockAdjustmentService service;

    StockAdjustmentController(StockAdjustmentService service) {
        this.service = service;
    }

    @Operation(operationId = "listStockAdjustments", summary = "Stock adjustments (page envelope)", description = "Newest first. status is PENDING_APPROVAL, "
            + "APPROVED, REJECTED or CANCELLED; q searches the number and the note (2+ characters); from / to "
            + "(yyyy-MM-dd, inclusive, Asia/Kolkata days) filter on the day it was written.")
    @ApiResponse(responseCode = "200", description = "One page of adjustments")
    @ApiResponse(responseCode = "400", description = "INVENTORY_SEARCH_TOO_SHORT, INVENTORY_DATE_RANGE_INVALID, "
            + "field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also another tenant's branch)")
    @GetMapping
    AdjustmentPage listAdjustments(@RequestParam(required = false) AdjustmentStatus status,
            @RequestParam(required = false) UUID branchId, @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(status, branchId, q, from, to, page, size);
    }

    @Operation(summary = "One stock adjustment with its lines", description = "ETag = its version (send it back in "
            + "If-Match to approve, reject or cancel). qtyBefore / qtyAfter on a line are set once it is approved.")
    @ApiResponse(responseCode = "200", description = "The adjustment")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_ADJUSTMENT_NOT_FOUND (also another tenant's)")
    @GetMapping("/{id}")
    ResponseEntity<AdjustmentView> getAdjustment(@PathVariable UUID id) {
        AdjustmentView a = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(a.version())).body(a);
    }

    @Operation(summary = "Record a stock adjustment (waits for approval; stock does not change yet)",
            description = "Idempotency-Key (8-64 of letters, digits . _ : -) makes a retry return the original "
                    + "document (status 201 with Idempotent-Replayed: true); the same key with different content is "
                    + "409 INVENTORY_IDEMPOTENCY_KEY_REUSED. qtyChange is signed decimal text: negative takes stock "
                    + "out, positive puts it in. One branch per adjustment (the branch of its batches), one line per "
                    + "batch, at most meno.inventory.adjustment-max-lines lines (default 100). The document number "
                    + "comes from the branch's ADJ number series for the current financial year. RULES (builder's, "
                    + "Prakalya to confirm): a line must fit the reason's direction; stock is added only to an "
                    + "ACTIVE batch that has not expired; a decrease cannot take a batch below zero.")
    @ApiResponse(responseCode = "201", description = "Recorded as PENDING_APPROVAL; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BATCH_NOT_FOUND (also another tenant's batch)")
    @ApiResponse(responseCode = "409", description = "INVENTORY_NEGATIVE_NOT_ALLOWED, "
            + "INVENTORY_IDEMPOTENCY_KEY_REUSED, INVENTORY_FINANCIAL_YEAR_NOT_OPEN, TENANCY_NUMBER_SERIES_MISSING / "
            + "_INACTIVE / _EXHAUSTED")
    @ApiResponse(responseCode = "422", description = "INVENTORY_ADJUSTMENT_REASON_UNKNOWN, "
            + "INVENTORY_ADJUSTMENT_MIXED_BRANCHES, INVENTORY_ADJUSTMENT_DUPLICATE_BATCH, "
            + "INVENTORY_ADJUSTMENT_DIRECTION_MISMATCH, INVENTORY_ADJUSTMENT_INCREASE_NOT_ALLOWED")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<AdjustmentView> createAdjustment(
            @RequestHeader(value = "Idempotency-Key", required = false) @Pattern(regexp = KEY) String idempotencyKey,
            @Valid @RequestBody NewAdjustmentRequest r) {
        Created c = service.create(new NewAdjustment(r.reasonCode(), r.note(), r.lines().stream()
                .map(l -> new NewAdjustmentLine(l.batchId(), l.qtyChange())).toList()), idempotencyKey);
        AdjustmentView a = c.adjustment();
        ResponseEntity.BodyBuilder res = ResponseEntity.created(URI.create("/api/v1/stock-adjustments/" + a.id()))
                .header(HttpHeaders.ETAG, Versions.etag(a.version()));
        if (c.replayed()) {
            res.header("Idempotent-Replayed", "true");
        }
        return res.body(a);
    }

    @Operation(summary = "Approve a pending adjustment (moves the stock)", description = "Needs "
            + "inventory.adjustment.approve and must be a DIFFERENT person from the one who wrote it (403 "
            + "INVENTORY_ADJUSTMENT_SELF_APPROVAL). If-Match: its version. In one transaction every line becomes an "
            + "ADJUSTMENT movement and moves the batch balance; if a decrease no longer fits (stock changed since) "
            + "nothing changes and the answer is 409 INVENTORY_NEGATIVE_NOT_ALLOWED. The body is optional: "
            + "decisionNote (3-200 characters).")
    @ApiResponse(responseCode = "200", description = "Approved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, INVENTORY_ADJUSTMENT_SELF_APPROVAL")
    @ApiResponse(responseCode = "404", description = "INVENTORY_ADJUSTMENT_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, INVENTORY_ADJUSTMENT_NOT_PENDING, "
            + "INVENTORY_NEGATIVE_NOT_ALLOWED")
    @ApiResponse(responseCode = "422", description = "INVENTORY_ADJUSTMENT_INCREASE_NOT_ALLOWED (the batch expired or "
            + "was blocked since)")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/{id}/approve")
    ResponseEntity<AdjustmentView> approve(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody(required = false) DecisionRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        return ok(service.approve(id, version, r == null ? null : r.decisionNote()));
    }

    @Operation(summary = "Reject a pending adjustment (stock does not change)", description = "Needs "
            + "inventory.adjustment.approve and must be a DIFFERENT person from the one who wrote it. If-Match: its "
            + "version. decisionNote (3-200 characters) is required.")
    @ApiResponse(responseCode = "200", description = "Rejected; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, INVENTORY_ADJUSTMENT_SELF_APPROVAL")
    @ApiResponse(responseCode = "404", description = "INVENTORY_ADJUSTMENT_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, INVENTORY_ADJUSTMENT_NOT_PENDING")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/reject", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<AdjustmentView> reject(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody RejectRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        return ok(service.reject(id, version, r.decisionNote()));
    }

    @Operation(summary = "Cancel your own pending adjustment (stock does not change)", description = "Needs "
            + "inventory.adjustment.create and only the person who wrote it may cancel. If-Match: its version.")
    @ApiResponse(responseCode = "200", description = "Cancelled; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, INVENTORY_ADJUSTMENT_CREATOR_ONLY")
    @ApiResponse(responseCode = "404", description = "INVENTORY_ADJUSTMENT_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, INVENTORY_ADJUSTMENT_NOT_PENDING")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/{id}/cancel")
    ResponseEntity<AdjustmentView> cancel(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.cancel(id, Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<AdjustmentView> ok(AdjustmentView a) {
        return ResponseEntity.status(HttpStatus.OK).header(HttpHeaders.ETAG, Versions.etag(a.version())).body(a);
    }

    /** Limits follow stock_adjustment (V202612051200); the line count limit is configuration, checked in the service. */
    record NewAdjustmentRequest(
            @NotBlank @Pattern(regexp = REASON) String reasonCode,
            @NotBlank @Size(max = 200) @Pattern(regexp = NO_CONTROL) String note,
            @NotEmpty @Valid List<NewLineRequest> lines) {
    }

    @Schema(name = "NewStockAdjustmentLine")
    record NewLineRequest(
            @NotNull UUID batchId,
            @NotNull @Pattern(regexp = QTY, message = "Use a number with up to 4 decimals, like -3 or 12.5.")
            String qtyChange) {
    }

    @Schema(name = "StockAdjustmentRejection")
    record RejectRequest(@NotBlank @Size(max = 200) @Pattern(regexp = NO_CONTROL) String decisionNote) {
    }

    @Schema(name = "StockAdjustmentApproval")
    record DecisionRequest(@Size(max = 200) @Pattern(regexp = NO_CONTROL) String decisionNote) {
    }
}
