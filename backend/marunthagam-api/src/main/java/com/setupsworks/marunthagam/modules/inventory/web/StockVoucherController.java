package com.setupsworks.marunthagam.modules.inventory.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockVoucherRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockVoucherReverseRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockVoucherDetailResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockVoucherOptionsResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockVoucherPageResponse;
import com.setupsworks.marunthagam.modules.inventory.service.StockVoucherService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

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

/** Stock inward / outward vouchers (IJX-01). */
@RestController
@org.springframework.validation.annotation.Validated
@RequestMapping(path = "/api/v1/stock-vouchers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock vouchers", description = "Stock received or given out without a purchase or a sale: samples, free goods, own use.")
class StockVoucherController {

    private final StockVoucherService service;

    StockVoucherController(StockVoucherService service) {
        this.service = service;
    }

    @Operation(operationId = "getStockVoucherOptions", summary = "Branches, the inward and outward reasons and what the person may do", description = "Needs inventory.voucher.view.")
    @ApiResponse(responseCode = "200", description = "Options")
    @RequiresPermission("inventory.voucher.view")
    @GetMapping("/options")
    StockVoucherOptionsResponse options() {
        return service.options();
    }

    @Operation(operationId = "listStockVouchers", summary = "Stock vouchers, newest first", description = "Needs inventory.voucher.view. direction IN or OUT, status POSTED or REVERSED, q (number, party or reference).")
    @ApiResponse(responseCode = "200", description = "One page")
    @ApiResponse(responseCode = "400", description = "INVENTORY_VOUCHER_DIRECTION_INVALID, INVENTORY_VOUCHER_STATUS_INVALID")
    @RequiresPermission("inventory.voucher.view")
    @GetMapping
    StockVoucherPageResponse list(@RequestParam(required = false) String direction, @RequestParam(required = false) String status, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(direction, status, branchId, q, page, size);
    }

    @Operation(operationId = "getStockVoucher", summary = "One voucher with its batches")
    @ApiResponse(responseCode = "200", description = "The voucher; ETag = version")
    @ApiResponse(responseCode = "404", description = "INVENTORY_VOUCHER_NOT_FOUND")
    @RequiresPermission("inventory.voucher.view")
    @GetMapping("/{id}")
    ResponseEntity<StockVoucherDetailResponse> get(@PathVariable UUID id) {
        return reply(HttpStatus.OK, service.get(id));
    }

    @Operation(operationId = "createStockVoucher", summary = "Post a stock inward or outward voucher",
            description = "Needs inventory.voucher.manage and work at the branch. Posts at once. Inward lines need item, batch number, expiry (not past), MRP, optional cost (0 for free goods) and quantity; "
                    + "outward lines need an active, unexpired batch of the branch and a quantity it holds. Takes the next number of the branch's Stock voucher series. Send an Idempotency-Key.")
    @ApiResponse(responseCode = "201", description = "Posted")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier post with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "INVENTORY_VOUCHER_* field errors")
    @ApiResponse(responseCode = "409", description = "INVENTORY_INSUFFICIENT_STOCK, TENANCY_NUMBER_SERIES_MISSING")
    @ApiResponse(responseCode = "422", description = "INVENTORY_VOUCHER_EXPIRED, INVENTORY_VOUCHER_BATCH_NOT_USABLE, INVENTORY_VOUCHER_DUPLICATE_BATCH, INVENTORY_VOUCHER_ITEM_INACTIVE")
    @RequiresPermission("inventory.voucher.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StockVoucherDetailResponse> create(@RequestBody StockVoucherRequest request, @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        StockVoucherService.Created c = service.create(request, idempotencyKey);
        return reply(c.replayed() ? HttpStatus.OK : HttpStatus.CREATED, c.voucher());
    }

    @Operation(operationId = "reverseStockVoucher", summary = "Reverse a posted voucher", description = "Opposite ledger rows; an inward voucher only while its stock is still there. If-Match = version; the reason is 3 to 200 characters.")
    @ApiResponse(responseCode = "200", description = "Reversed")
    @ApiResponse(responseCode = "409", description = "INVENTORY_STOCK_ALREADY_USED, INVENTORY_VOUCHER_NOT_POSTED, COMMON_VERSION_CONFLICT")
    @RequiresPermission("inventory.voucher.manage")
    @PostMapping(path = "/{id}/reverse", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StockVoucherDetailResponse> reverse(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch, @RequestBody StockVoucherReverseRequest request) {
        return reply(HttpStatus.OK, service.reverse(id, request.reason(), Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<StockVoucherDetailResponse> reply(HttpStatus status, StockVoucherDetailResponse d) {
        ResponseEntity.BodyBuilder b = ResponseEntity.status(status).header(HttpHeaders.ETAG, Versions.etag(d.version()));
        if (status == HttpStatus.CREATED) {
            b.location(URI.create("/api/v1/stock-vouchers/" + d.id()));
        }
        return b.body(d);
    }
}
