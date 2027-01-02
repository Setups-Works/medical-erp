package com.setupsworks.marunthagam.modules.inventory.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.dto.request.LocationMoveRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.LocationMoveResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.LocationStockPageResponse;
import com.setupsworks.marunthagam.modules.inventory.service.LocationStockService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Stock by location and moves between a branch's warehouses (MKT-06). */
@RestController
@RequestMapping(path = "/api/v1/stock", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock locations", description = "What each warehouse of a branch holds, and moving stock between them.")
class LocationStockController {

    private static final String KEY = "[A-Za-z0-9._:-]{8,64}";

    private final LocationStockService service;

    LocationStockController(LocationStockService service) {
        this.service = service;
    }

    @Operation(operationId = "listStockLocations", summary = "Stock per location (page envelope with totals per warehouse)",
            description = "Batch stock split by the warehouse that holds it (MKT-06). Stock that was never moved into "
                    + "a warehouse has warehouseId null (\"not assigned\"). branchId limits to one branch; "
                    + "warehouseId limits to one warehouse; unassigned=true shows only stock with no warehouse; q "
                    + "searches medicine name, code and batch no (2+ characters). totals has one entry per location "
                    + "over the branch and q filter, whatever warehouse is chosen. Quantities are decimal text with "
                    + "4 decimals. Needs inventory.stock.view.")
    @ApiResponse(responseCode = "200", description = "One page of batch-by-location lines and the totals per location")
    @ApiResponse(responseCode = "400", description = "INVENTORY_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also another tenant's branch)")
    @RequiresPermission("inventory.stock.view")
    @GetMapping("/locations")
    LocationStockPageResponse list(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) UUID warehouseId, @RequestParam(defaultValue = "false") boolean unassigned,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(branchId, warehouseId, unassigned, q, page, size);
    }

    @Operation(operationId = "moveStockBetweenLocations", summary = "Move stock between two warehouses of one branch",
            description = "Moves qty of a batch from one location to another of the batch's own branch (null = not "
                    + "assigned to a warehouse). One immutable move document and two ledger rows (TRANSFER_OUT, "
                    + "TRANSFER_IN) in one transaction; the branch total does not change. Needs "
                    + "inventory.location.manage. Idempotency-Key (8-64 of letters, digits . _ : -) makes a retry "
                    + "return the original (201 with Idempotent-Replayed: true); the same key with different content "
                    + "is 409 INVENTORY_IDEMPOTENCY_KEY_REUSED. A location never goes below zero "
                    + "(409 INVENTORY_LOCATION_INSUFFICIENT).")
    @ApiResponse(responseCode = "201", description = "Moved")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BATCH_NOT_FOUND, INVENTORY_LOCATION_NOT_FOUND (also "
            + "another tenant's)")
    @ApiResponse(responseCode = "409", description = "INVENTORY_LOCATION_INSUFFICIENT, INVENTORY_IDEMPOTENCY_KEY_REUSED")
    @ApiResponse(responseCode = "422", description = "INVENTORY_LOCATION_SAME, INVENTORY_LOCATION_OTHER_BRANCH, "
            + "INVENTORY_LOCATION_INACTIVE")
    @RequiresPermission("inventory.location.manage")
    @PostMapping(path = "/location-moves", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<LocationMoveResponse> move(
            @RequestHeader(value = "Idempotency-Key", required = false) @Pattern(regexp = KEY) String idempotencyKey,
            @Valid @RequestBody LocationMoveRequest r) {
        LocationStockService.Moved m = service.move(r, idempotencyKey);
        ResponseEntity.BodyBuilder res = ResponseEntity.created(URI.create("/api/v1/stock/location-moves/" + m.move().id()));
        if (m.replayed()) {
            res.header("Idempotent-Replayed", "true");
        }
        return res.body(m.move());
    }
}
