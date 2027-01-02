package com.setupsworks.marunthagam.modules.inventory.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockTransferReasonRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockTransferRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockTransferDetailResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockTransferOptionsResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockTransferPageResponse;
import com.setupsworks.marunthagam.modules.inventory.service.StockTransferService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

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

/** Branch-to-branch stock transfers (INV-08 core): send, list, receive, cancel. */
@RestController
@org.springframework.validation.annotation.Validated
@RequestMapping(path = "/api/v1/stock-transfers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock transfers", description = "Stock sent from one branch to another: in transit until the receiver confirms.")
class StockTransferController {

    private final StockTransferService service;

    StockTransferController(StockTransferService service) {
        this.service = service;
    }

    @Operation(operationId = "getStockTransferOptions", summary = "Branches to send from and to, and what the person may do", description = "Needs inventory.transfer.view.")
    @ApiResponse(responseCode = "200", description = "Options")
    @RequiresPermission("inventory.transfer.view")
    @GetMapping("/options")
    StockTransferOptionsResponse options() {
        return service.options();
    }

    @Operation(operationId = "listStockTransfers", summary = "Stock transfers, newest first",
            description = "Needs inventory.transfer.view. Filter by status (IN_TRANSIT, RECEIVED, CANCELLED), sending or receiving branch, or indent.")
    @ApiResponse(responseCode = "200", description = "One page")
    @ApiResponse(responseCode = "400", description = "INVENTORY_TRANSFER_STATUS_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @RequiresPermission("inventory.transfer.view")
    @GetMapping
    StockTransferPageResponse list(@RequestParam(required = false) String status, @RequestParam(required = false) UUID fromBranchId,
            @RequestParam(required = false) UUID toBranchId, @RequestParam(required = false) UUID indentId,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(status, fromBranchId, toBranchId, indentId, page, size);
    }

    @Operation(operationId = "getStockTransfer", summary = "One stock transfer with its batches")
    @ApiResponse(responseCode = "200", description = "The transfer; ETag = version")
    @ApiResponse(responseCode = "404", description = "INVENTORY_TRANSFER_NOT_FOUND")
    @RequiresPermission("inventory.transfer.view")
    @GetMapping("/{id}")
    ResponseEntity<StockTransferDetailResponse> get(@PathVariable UUID id) {
        StockTransferDetailResponse d = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }

    @Operation(operationId = "createStockTransfer", summary = "Send stock to another branch",
            description = "Needs inventory.transfer.manage and work at the sending branch. Takes the next number of the sending branch's "
                    + "Stock transfer series. Each medicine is taken from unexpired, active batches, earliest expiry first; the whole "
                    + "quantity must be there. The transfer is IN_TRANSIT until the receiving branch confirms.")
    @ApiResponse(responseCode = "201", description = "Sent; ETag set")
    @ApiResponse(responseCode = "400", description = "INVENTORY_TRANSFER_LINES_REQUIRED, INVENTORY_TRANSFER_QTY_INVALID, INVENTORY_TRANSFER_BRANCHES_INVALID, INVENTORY_TRANSFER_BRANCH_INVALID, INVENTORY_TRANSFER_NOTES_INVALID")
    @ApiResponse(responseCode = "409", description = "INVENTORY_INSUFFICIENT_STOCK, TENANCY_NUMBER_SERIES_MISSING")
    @ApiResponse(responseCode = "422", description = "INVENTORY_TRANSFER_DUPLICATE_ITEM, INVENTORY_TRANSFER_NO_FINANCIAL_YEAR")
    @RequiresPermission("inventory.transfer.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StockTransferDetailResponse> create(@RequestBody StockTransferRequest request) {
        StockTransferDetailResponse d = service.create(request);
        return ResponseEntity.created(URI.create("/api/v1/stock-transfers/" + d.id()))
                .header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }

    @Operation(operationId = "receiveStockTransfer", summary = "Receive a transfer in transit",
            description = "Needs inventory.transfer.manage and work at the receiving branch. If-Match = version. The stock goes into the receiving branch's own batches.")
    @ApiResponse(responseCode = "200", description = "Received")
    @ApiResponse(responseCode = "409", description = "INVENTORY_TRANSFER_NOT_IN_TRANSIT, COMMON_VERSION_CONFLICT")
    @RequiresPermission("inventory.transfer.manage")
    @PostMapping("/{id}/receive")
    ResponseEntity<StockTransferDetailResponse> receive(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch) {
        StockTransferDetailResponse d = service.receive(id, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }

    @Operation(operationId = "cancelStockTransfer", summary = "Cancel a transfer still in transit",
            description = "Needs inventory.transfer.manage and work at the sending branch. If-Match = version. Each line returns to its own batch.")
    @ApiResponse(responseCode = "200", description = "Cancelled")
    @ApiResponse(responseCode = "400", description = "INVENTORY_TRANSFER_REASON_INVALID")
    @ApiResponse(responseCode = "409", description = "INVENTORY_TRANSFER_NOT_IN_TRANSIT, INVENTORY_TRANSFER_INVOICED, COMMON_VERSION_CONFLICT")
    @RequiresPermission("inventory.transfer.manage")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StockTransferDetailResponse> cancel(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch,
            @RequestBody StockTransferReasonRequest request) {
        StockTransferDetailResponse d = service.cancel(id, request.reason(), Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }
}
