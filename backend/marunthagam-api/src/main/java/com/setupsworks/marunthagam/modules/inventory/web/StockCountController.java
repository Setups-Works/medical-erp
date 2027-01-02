package com.setupsworks.marunthagam.modules.inventory.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockCountEntriesRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockCountReasonRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockCountRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockCountDetailResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockCountOptionsResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockCountPageResponse;
import com.setupsworks.marunthagam.modules.inventory.service.StockCountService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Physical stock count / cycle count (INV-09). */
@RestController
@org.springframework.validation.annotation.Validated
@RequestMapping(path = "/api/v1/stock-counts", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock counts", description = "Count what is on the shelf against the system, then post the differences into the stock ledger.")
class StockCountController {

    private final StockCountService service;

    StockCountController(StockCountService service) {
        this.service = service;
    }

    @Operation(operationId = "getStockCountOptions", summary = "Branches to count at, limits and what the person may do", description = "Needs inventory.count.view.")
    @ApiResponse(responseCode = "200", description = "Options")
    @RequiresPermission("inventory.count.view")
    @GetMapping("/options")
    StockCountOptionsResponse options() {
        return service.options();
    }

    @Operation(operationId = "listStockCounts", summary = "Stock counts, newest first", description = "Needs inventory.count.view. status COUNTING, POSTED or CANCELLED.")
    @ApiResponse(responseCode = "200", description = "One page")
    @ApiResponse(responseCode = "400", description = "INVENTORY_COUNT_STATUS_INVALID")
    @RequiresPermission("inventory.count.view")
    @GetMapping
    StockCountPageResponse list(@RequestParam(required = false) String status, @RequestParam(required = false) UUID branchId, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(status, branchId, page, size);
    }

    @Operation(operationId = "getStockCount", summary = "One count with every batch, what the system holds, what was counted and the difference with its value")
    @ApiResponse(responseCode = "200", description = "The count; ETag = version")
    @ApiResponse(responseCode = "404", description = "INVENTORY_COUNT_NOT_FOUND")
    @RequiresPermission("inventory.count.view")
    @GetMapping("/{id}")
    ResponseEntity<StockCountDetailResponse> get(@PathVariable UUID id) {
        return reply(HttpStatus.OK, service.get(id));
    }

    @Operation(operationId = "createStockCount", summary = "Start a count (a snapshot of what the system holds)",
            description = "Needs inventory.count.manage and work at the branch. scope ALL counts every batch of the branch that holds stock; ITEMS (with itemIds) is a cycle count of those medicines. "
                    + "Takes the next number of the branch's Stock count series. Send an Idempotency-Key.")
    @ApiResponse(responseCode = "201", description = "Started")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier start with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "INVENTORY_COUNT_SCOPE_INVALID, INVENTORY_COUNT_ITEMS_INVALID, INVENTORY_COUNT_BRANCH_INVALID, INVENTORY_COUNT_NOTES_INVALID")
    @ApiResponse(responseCode = "409", description = "TENANCY_NUMBER_SERIES_MISSING")
    @ApiResponse(responseCode = "422", description = "INVENTORY_COUNT_NOTHING_TO_COUNT, INVENTORY_COUNT_TOO_MANY_LINES, INVENTORY_COUNT_NO_FINANCIAL_YEAR")
    @RequiresPermission("inventory.count.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StockCountDetailResponse> create(@RequestBody StockCountRequest request, @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        StockCountService.Created c = service.create(request, idempotencyKey);
        return reply(c.replayed() ? HttpStatus.OK : HttpStatus.CREATED, c.count());
    }

    @Operation(operationId = "enterStockCount", summary = "Save counted quantities",
            description = "Needs inventory.count.manage. One entry per line: the counted quantity (0 or more, up to 3 decimals) or empty to clear it. Only while counting. If-Match = version.")
    @ApiResponse(responseCode = "200", description = "The count with the differences")
    @ApiResponse(responseCode = "400", description = "INVENTORY_COUNT_QTY_INVALID, INVENTORY_COUNT_ENTRIES_REQUIRED, INVENTORY_COUNT_ENTRIES_INVALID")
    @ApiResponse(responseCode = "404", description = "INVENTORY_COUNT_LINE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "INVENTORY_COUNT_NOT_COUNTING, COMMON_VERSION_CONFLICT")
    @RequiresPermission("inventory.count.manage")
    @PutMapping(path = "/{id}/entries", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StockCountDetailResponse> enter(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch, @RequestBody StockCountEntriesRequest request) {
        return reply(HttpStatus.OK, service.enter(id, request.entries(), Versions.fromIfMatch(ifMatch)));
    }

    @Operation(operationId = "postStockCount", summary = "Post the differences into the stock ledger",
            description = "Needs inventory.count.post. One COUNT ledger row per counted line that differs (counted minus the snapshot, applied to the balance as it is now). A difference that would take a balance below zero refuses the post. If-Match = version.")
    @ApiResponse(responseCode = "200", description = "Posted")
    @ApiResponse(responseCode = "409", description = "INVENTORY_COUNT_BALANCE_NEGATIVE, INVENTORY_COUNT_NOT_COUNTING, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "INVENTORY_COUNT_NOTHING_COUNTED")
    @RequiresPermission("inventory.count.post")
    @PostMapping("/{id}/post")
    ResponseEntity<StockCountDetailResponse> post(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch) {
        return reply(HttpStatus.OK, service.post(id, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(operationId = "cancelStockCount", summary = "Cancel a count that has not been posted", description = "Needs inventory.count.manage. Nothing changed in stock. If-Match = version.")
    @ApiResponse(responseCode = "200", description = "Cancelled")
    @ApiResponse(responseCode = "400", description = "INVENTORY_COUNT_REASON_INVALID")
    @ApiResponse(responseCode = "409", description = "INVENTORY_COUNT_NOT_COUNTING, COMMON_VERSION_CONFLICT")
    @RequiresPermission("inventory.count.manage")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StockCountDetailResponse> cancel(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch, @RequestBody StockCountReasonRequest request) {
        return reply(HttpStatus.OK, service.cancel(id, request.reason(), Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<StockCountDetailResponse> reply(HttpStatus status, StockCountDetailResponse d) {
        ResponseEntity.BodyBuilder b = ResponseEntity.status(status).header(HttpHeaders.ETAG, Versions.etag(d.version()));
        if (status == HttpStatus.CREATED) {
            b.location(URI.create("/api/v1/stock-counts/" + d.id()));
        }
        return b.body(d);
    }
}
