package com.setupsworks.marunthagam.modules.purchase.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.purchase.dto.request.GoodsReceiptCancelRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.GoodsReceiptCreateRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.GoodsReceiptFilter;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GoodsReceiptDetailResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GoodsReceiptOptionsResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GoodsReceiptPageResponse;
import com.setupsworks.marunthagam.modules.purchase.service.GoodsReceiptService.Created;
import com.setupsworks.marunthagam.modules.purchase.service.GoodsReceiptService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Goods received notes (PUR-03, /purchase/grn). Thin: validates the request, calls the service, maps nothing (the
 * service returns the response records). Permissions are checked here; the tenant comes from the token
 * only, the branch is chosen among the person's own branches and checked server-side.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/goods-receipts", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Goods received notes", description = "A record of what arrived from a supplier: per medicine the batch, "
        + "expiry, MRP and the received, free, short, excess and damaged quantities. It does NOT change stock yet "
        + "(no batches or stock ledger exist). Status: DRAFT, CANCELLED. Quantities are decimal text with 3 "
        + "decimals, MRP decimal text with 4.")
@RequiresPermission("purchase.grn.view")
class GoodsReceiptController {

    private final GoodsReceiptService service;

    GoodsReceiptController(GoodsReceiptService service) {
        this.service = service;
    }

    @Operation(summary = "Goods received notes (page envelope)",
            description = "Notes of every branch of the tenant, newest first. Filters (all optional): status "
                    + "(DRAFT, CANCELLED), supplierId, branchId, q (note number, supplier challan / bill number or "
                    + "supplier name, 2+ characters), from / to (receipt date, inclusive). Needs purchase.grn.view.")
    @ApiResponse(responseCode = "200", description = "One page of notes")
    @ApiResponse(responseCode = "400", description = "PURCHASE_SEARCH_TOO_SHORT, PURCHASE_GRN_STATUS_INVALID, "
            + "PURCHASE_GRN_DATE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    GoodsReceiptPageResponse list(@RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) UUID supplierId, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.list(new GoodsReceiptFilter(status, supplierId, branchId, q, from, to), page, size);
    }

    @Operation(summary = "What the receive screen needs",
            description = "The branches the signed-in person may receive goods at, the limits (maximum lines, "
                    + "lengths) and the statuses. Needs purchase.grn.manage.")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @RequiresPermission("purchase.grn.manage")
    @GetMapping("/options")
    GoodsReceiptOptionsResponse options() {
        return service.options();
    }

    @Operation(summary = "One goods received note with its lines",
            description = "ETag = the version; send it back in If-Match to cancel. Each line says whether its batch "
                    + "was already expired on the receipt date (expired). Needs purchase.grn.view.")
    @ApiResponse(responseCode = "200", description = "The note")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PURCHASE_GRN_NOT_FOUND (also another tenant's note)")
    @GetMapping("/{id}")
    ResponseEntity<GoodsReceiptDetailResponse> get(@PathVariable UUID id) {
        GoodsReceiptDetailResponse receipt = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(receipt.version())).body(receipt);
    }

    @Operation(summary = "Record a goods received note (as a draft)",
            description = "Needs purchase.grn.manage. Takes the next number of the branch's Goods received note "
                    + "series for the financial year of today, in the same transaction. The receipt date is today. "
                    + "branchId may be left out when the person works at one branch only. Per line: batchNo (1 to "
                    + "30 characters), expiryDate (after mfgDate when given), mrp (above 0), receivedQty (0 or "
                    + "more), freeQty / shortQty / excessQty / damagedQty (0 when left out). Something must have "
                    + "arrived (received + free + damaged above 0), damaged is at most received, and a line is "
                    + "short or excess, not both. Nothing is added to stock. purchaseOrderIds links "
                    + "the note to the orders it fills: received less damaged counts against their pending lines, oldest "
                    + "order first. Send an Idempotency-Key (UUID): "
                    + "repeating the request with the same key returns the same note (200) instead of a second one.")
    @ApiResponse(responseCode = "201", description = "Created; Location and ETag set")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier create with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "Field errors, PURCHASE_GRN_LINES_REQUIRED, "
            + "PURCHASE_GRN_TOO_MANY_LINES, PURCHASE_GRN_QTY_INVALID, PURCHASE_GRN_MRP_INVALID, "
            + "PURCHASE_GRN_BATCH_INVALID, PURCHASE_GRN_EXPIRY_REQUIRED, PURCHASE_GRN_EXPIRY_BEFORE_MFG, "
            + "PURCHASE_GRN_MFG_IN_FUTURE, PURCHASE_GRN_CHALLAN_DATE_INVALID, PURCHASE_GRN_CHALLAN_NO_INVALID, "
            + "PURCHASE_GRN_NOTES_INVALID, PURCHASE_GRN_BRANCH_REQUIRED, PURCHASE_GRN_BRANCH_INVALID, "
            + "PURCHASE_GRN_TOO_MANY_ORDERS")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND, PURCHASE_GRN_ITEM_NOT_FOUND, "
            + "PURCHASE_ORDER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "TENANCY_NUMBER_SERIES_MISSING (no Goods received note series "
            + "for the branch and year), TENANCY_NUMBER_SERIES_INACTIVE, TENANCY_NUMBER_SERIES_EXHAUSTED")
    @ApiResponse(responseCode = "422", description = "PURCHASE_GRN_SUPPLIER_INACTIVE, PURCHASE_GRN_ITEM_INACTIVE, "
            + "CATALOG_ITEM_DISCONTINUED, PURCHASE_GRN_DUPLICATE_BATCH, PURCHASE_GRN_NOTHING_RECEIVED, "
            + "PURCHASE_GRN_DAMAGED_EXCEEDS_RECEIVED, PURCHASE_GRN_SHORT_AND_EXCESS, PURCHASE_GRN_NO_BRANCH, "
            + "PURCHASE_GRN_NO_FINANCIAL_YEAR, COMMON_IDEMPOTENCY_MISMATCH, PURCHASE_GRN_ORDER_NOT_OPEN, "
            + "PURCHASE_GRN_ORDER_SUPPLIER_MISMATCH, PURCHASE_GRN_ORDER_BRANCH_MISMATCH, "
            + "PURCHASE_GRN_ORDER_NOTHING_PENDING, PURCHASE_GRN_ORDER_NO_MATCH")
    @RequiresPermission("purchase.grn.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<GoodsReceiptDetailResponse> create(@Valid @RequestBody GoodsReceiptCreateRequest r,
            @Parameter(description = "Client-generated UUID; repeat it when retrying the same create")
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        Created created = service.create(r,
                idempotencyKey);
        GoodsReceiptDetailResponse receipt = created.receipt();
        ResponseEntity.BodyBuilder res = created.replayed() ? ResponseEntity.ok()
                : ResponseEntity.status(HttpStatus.CREATED);
        return res.location(URI.create("/api/v1/goods-receipts/" + receipt.id()))
                .header(HttpHeaders.ETAG, Versions.etag(receipt.version())).body(receipt);
    }

    @Operation(summary = "Change a draft goods received note",
            description = "Only while DRAFT and before its check-in is completed. Supplier, challan, notes and lines are "
                    + "replaced; the number, the receipt date, the branch and the linked purchase orders stay "
                    + "(branchId and purchaseOrderIds are not read). Same checks as recording it. No stock moves. "
                    + "If-Match = the version. Needs purchase.grn.manage.")
    @ApiResponse(responseCode = "200", description = "Changed; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors and PURCHASE_GRN_* as when recording a note")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "The note, the supplier or a medicine does not exist")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PURCHASE_GRN_NOT_EDITABLE")
    @ApiResponse(responseCode = "422", description = "Business rules as when recording a note")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @RequiresPermission("purchase.grn.manage")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<GoodsReceiptDetailResponse> update(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody GoodsReceiptCreateRequest r) {
        GoodsReceiptDetailResponse receipt = service.update(id, r, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(receipt.version())).body(receipt);
    }

    @Operation(summary = "Cancel a goods received note",
            description = "DRAFT to CANCELLED with a reason (1 to 200 characters). If-Match = the version. The note "
                    + "stays on record and can't be changed again. Needs purchase.grn.manage.")
    @ApiResponse(responseCode = "200", description = "Cancelled; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "PURCHASE_GRN_REASON_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PURCHASE_GRN_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PURCHASE_GRN_NOT_CANCELLABLE")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @RequiresPermission("purchase.grn.manage")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<GoodsReceiptDetailResponse> cancel(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody GoodsReceiptCancelRequest r) {
        GoodsReceiptDetailResponse receipt = service.cancel(id, r, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(receipt.version())).body(receipt);
    }

}
