package com.setupsworks.marunthagam.modules.inventory.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.inventory.dto.request.AdjustmentStatusFilter;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockAdjustmentApprovalRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockAdjustmentRejectionRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockAdjustmentRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockAdjustmentPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockAdjustmentResponse;
import com.setupsworks.marunthagam.modules.inventory.service.StockAdjustmentService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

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

/** Stock adjustment (/inventory/adjustments, INV-07). The permission is on each method; tenant from the token. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/stock-adjustments", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock adjustments", description = "Record, approve, reject and cancel manual stock changes.")
class StockAdjustmentController {

    private static final String KEY = "[A-Za-z0-9._:-]{8,64}";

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
    @RequiresPermission("inventory.adjustment.view")
    @GetMapping
    StockAdjustmentPageResponse listAdjustments(@RequestParam(required = false) AdjustmentStatusFilter status,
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
    @RequiresPermission("inventory.adjustment.view")
    @GetMapping("/{id}")
    ResponseEntity<StockAdjustmentResponse> getAdjustment(@PathVariable UUID id) {
        StockAdjustmentResponse a = service.get(id);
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
    @RequiresPermission("inventory.adjustment.create")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StockAdjustmentResponse> createAdjustment(
            @RequestHeader(value = "Idempotency-Key", required = false) @Pattern(regexp = KEY) String idempotencyKey,
            @Valid @RequestBody StockAdjustmentRequest r) {
        StockAdjustmentService.Created c = service.create(r, idempotencyKey);
        StockAdjustmentResponse a = c.adjustment();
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
    @RequiresPermission("inventory.adjustment.approve")
    @PostMapping("/{id}/approve")
    ResponseEntity<StockAdjustmentResponse> approve(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody(required = false) StockAdjustmentApprovalRequest r) {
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
    @RequiresPermission("inventory.adjustment.approve")
    @PostMapping(path = "/{id}/reject", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StockAdjustmentResponse> reject(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody StockAdjustmentRejectionRequest r) {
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
    @RequiresPermission("inventory.adjustment.create")
    @PostMapping("/{id}/cancel")
    ResponseEntity<StockAdjustmentResponse> cancel(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.cancel(id, Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<StockAdjustmentResponse> ok(StockAdjustmentResponse a) {
        return ResponseEntity.status(HttpStatus.OK).header(HttpHeaders.ETAG, Versions.etag(a.version())).body(a);
    }
}
