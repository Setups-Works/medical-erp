package com.setupsworks.marunthagam.modules.returns.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.returns.dto.request.PurchaseReturnCancelRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.PurchaseReturnCreateRequest;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnCreatedResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnOptionsResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnPageResponse;
import com.setupsworks.marunthagam.modules.returns.service.PurchaseReturnDraftService;
import com.setupsworks.marunthagam.modules.returns.service.PurchaseReturnPostingService;
import com.setupsworks.marunthagam.modules.returns.service.PurchaseReturnService;
import com.setupsworks.marunthagam.modules.returns.service.PurchaseReturnService.Filters;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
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

/**
 * Purchase returns to suppliers (RET-03), history only: /purchase/returns?supplier=[id]. Thin: validates the request,
 * calls the service, maps nothing (the service returns the response records). Permissions are checked in the service;
 * the tenant comes from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/purchase-returns", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("returns.purchase.view")
@Tag(name = "Purchase returns", description = "Goods returned to a supplier. A return is batch-wise. Status: DRAFT, "
        + "POSTED, CANCELLED. Money is decimal text with 4 decimals, quantities decimal text with 3. A draft is a "
        + "record only; posting it takes the stock out and raises the debit note.")
class PurchaseReturnController {

    private final PurchaseReturnService service;

    private final PurchaseReturnDraftService drafts;

    private final PurchaseReturnPostingService posting;

    PurchaseReturnController(PurchaseReturnService service, PurchaseReturnDraftService drafts,
            PurchaseReturnPostingService posting) {
        this.posting = posting;
        this.service = service;
        this.drafts = drafts;
    }

    @Operation(summary = "Save a draft purchase return",
            description = "Needs returns.purchase.manage. Takes the next number of the branch's Purchase return series "
                    + "for today's financial year. The return date is today. branchId may be left out when the person "
                    + "works at one branch only. Each line is a batch of that branch, once, for no more than it has on "
                    + "hand; the rate is per unit before GST. Nothing leaves stock. Send an Idempotency-Key (UUID): "
                    + "the same key returns the same return (200).")
    @ApiResponse(responseCode = "201", description = "Created; Location and ETag set")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier create with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "Field errors, RETURNS_REASON_INVALID, RETURNS_LINES_REQUIRED, "
            + "RETURNS_TOO_MANY_LINES, RETURNS_BATCH_REQUIRED, RETURNS_QTY_INVALID, RETURNS_RATE_INVALID, "
            + "RETURNS_NOTES_INVALID, RETURNS_BRANCH_REQUIRED, RETURNS_BRANCH_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND, RETURNS_BATCH_NOT_FOUND (also another "
            + "tenant's)")
    @ApiResponse(responseCode = "409", description = "TENANCY_NUMBER_SERIES_*")
    @ApiResponse(responseCode = "422", description = "RETURNS_SUPPLIER_INACTIVE, RETURNS_DUPLICATE_BATCH, "
            + "RETURNS_BATCH_OTHER_BRANCH, RETURNS_QTY_EXCEEDS_STOCK, RETURNS_NO_BRANCH, RETURNS_NO_FINANCIAL_YEAR, "
            + "COMMON_IDEMPOTENCY_MISMATCH")
    @RequiresPermission("returns.purchase.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PurchaseReturnDetailResponse> create(@Valid @RequestBody PurchaseReturnCreateRequest body,
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        PurchaseReturnCreatedResponse c = drafts.create(body, idempotencyKey);
        PurchaseReturnDetailResponse r = c.purchaseReturn();
        ResponseEntity.BodyBuilder reply = c.replayed() ? ResponseEntity.ok()
                : ResponseEntity.created(URI.create("/api/v1/purchase-returns/" + r.id()));
        return reply.header(HttpHeaders.ETAG, Versions.etag(r.version())).body(r);
    }

    @Operation(summary = "Cancel a draft purchase return",
            description = "Needs returns.purchase.manage and If-Match. Only a draft; the reason is kept.")
    @ApiResponse(responseCode = "200", description = "Cancelled")
    @ApiResponse(responseCode = "400", description = "RETURNS_CANCEL_REASON_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_PURCHASE_RETURN_NOT_FOUND (also another tenant's return)")
    @ApiResponse(responseCode = "409", description = "RETURNS_NOT_CANCELLABLE, COMMON_VERSION_CONFLICT")
    @RequiresPermission("returns.purchase.manage")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PurchaseReturnDetailResponse> cancel(@PathVariable UUID id, @Valid @RequestBody PurchaseReturnCancelRequest body,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        PurchaseReturnDetailResponse r = drafts.cancel(id, body.reason(), Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(r.version())).body(r);
    }

    @Operation(summary = "Post a draft purchase return",
            description = "Needs returns.purchase.manage and If-Match. In one transaction the stock leaves the batches, "
                    + "a debit note is raised with the GST the supplier billed for each batch, and its voucher is "
                    + "posted. Send an Idempotency-Key (UUID) to repeat safely.")
    @ApiResponse(responseCode = "200", description = "Posted")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_PURCHASE_RETURN_NOT_FOUND (also another tenant's return)")
    @ApiResponse(responseCode = "409", description = "RETURNS_NOT_POSTABLE, RETURNS_APPROVAL_PENDING, "
            + "INVENTORY_INSUFFICIENT_STOCK, COMMON_VERSION_CONFLICT, TENANCY_NUMBER_SERIES_*")
    @ApiResponse(responseCode = "422", description = "RETURNS_BATCH_NOT_BOUGHT, RETURNS_NO_FINANCIAL_YEAR")
    @RequiresPermission("returns.purchase.manage")
    @PostMapping("/{id}/post")
    ResponseEntity<PurchaseReturnDetailResponse> post(@PathVariable UUID id,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        PurchaseReturnDetailResponse r = posting.post(id, Versions.fromIfMatch(ifMatch), idempotencyKey);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(r.version())).body(r);
    }

    @Operation(summary = "Purchase returns (page envelope)",
            description = "Returns of every branch of the tenant, newest first. Filters (all optional): status "
                    + "(DRAFT, POSTED, CANCELLED), supplierId, branchId, reason (a code from /options), q (return "
                    + "number or supplier name, 2+ characters), from / to (return date, inclusive). Needs "
                    + "returns.purchase.view.")
    @ApiResponse(responseCode = "200", description = "One page of returns")
    @ApiResponse(responseCode = "400", description = "RETURNS_SEARCH_TOO_SHORT, RETURNS_STATUS_INVALID, "
            + "RETURNS_REASON_INVALID, RETURNS_DATE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    PurchaseReturnPageResponse list(@RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) UUID supplierId, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @Size(max = 30) String reason,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.list(new Filters(status, supplierId, branchId, reason, q, from, to), page, size);
    }

    @Operation(summary = "What the history screen needs",
            description = "The return reasons and the statuses, for the filters. Needs returns.purchase.view.")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    PurchaseReturnOptionsResponse options() {
        return service.options();
    }

    @Operation(summary = "One purchase return with its lines",
            description = "ETag = the version. Needs returns.purchase.view.")
    @ApiResponse(responseCode = "200", description = "The return")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_PURCHASE_RETURN_NOT_FOUND (also another tenant's return)")
    @GetMapping("/{id}")
    ResponseEntity<PurchaseReturnDetailResponse> get(@PathVariable UUID id) {
        PurchaseReturnDetailResponse r = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(r.version())).body(r);
    }

}
