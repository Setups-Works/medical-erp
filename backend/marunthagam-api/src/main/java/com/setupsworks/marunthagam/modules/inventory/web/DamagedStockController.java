package com.setupsworks.marunthagam.modules.inventory.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.dto.request.DamagedMoveRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.DamagedStockView;
import com.setupsworks.marunthagam.modules.inventory.dto.response.DamagedMoveResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.DamagedPageResponse;
import com.setupsworks.marunthagam.modules.inventory.service.DamagedStockService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The damaged stock bucket (/inventory/damaged). Thin: the permission is on each method; the tenant is the token's. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/stock/damaged", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Damaged stock", description = "Stock written off as damaged, per batch, against supplier breakage claims.")
class DamagedStockController {

    private final DamagedStockService service;

    DamagedStockController(DamagedStockService service) {
        this.service = service;
    }

    @Operation(summary = "Damaged stock bucket (page envelope)",
            description = "One row per batch that has goods which can't be sold but are still in the shop, latest "
                    + "first. damagedQty is what is there now; claimedQty is what open, submitted or "
                    + "settled breakage claims of the same branch already ask for; unclaimedQty is the rest. q "
                    + "searches medicine name, code and batch number (2+ characters); view is ALL or UNCLAIMED. "
                    + "totals cover the whole filtered list. Needs inventory.adjustment.view. Quantities and money "
                    + "are decimal text with 4 decimals; value is null for a batch with no cost.")
    @ApiResponse(responseCode = "200", description = "One page")
    @ApiResponse(responseCode = "400", description = "INVENTORY_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also another tenant's branch)")
    @RequiresPermission("inventory.adjustment.view")
    @GetMapping
    DamagedPageResponse list(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(defaultValue = "ALL") DamagedStockView view,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(q, branchId, view, page, size);
    }

    @Operation(operationId = "moveDamagedStock", summary = "Put damaged goods back on the shelf, or record that they were thrown away",
            description = "Needs inventory.adjustment.approve. PUT_BACK adds the quantity to saleable stock and needs an active batch that has not expired. "
                    + "Send an Idempotency-Key (UUID) to repeat safely.")
    @ApiResponse(responseCode = "200", description = "What is left in damaged stock")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BATCH_NOT_FOUND (also another tenant's batch)")
    @ApiResponse(responseCode = "409", description = "INVENTORY_DAMAGED_NOT_ENOUGH")
    @ApiResponse(responseCode = "422", description = "INVENTORY_DAMAGED_PUT_BACK_REFUSED")
    @RequiresPermission("inventory.adjustment.approve")
    @PostMapping(path = "/{batchId}/moves", consumes = MediaType.APPLICATION_JSON_VALUE)
    DamagedMoveResponse move(@PathVariable UUID batchId, @Valid @RequestBody DamagedMoveRequest body,
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        return service.move(batchId, body, idempotencyKey);
    }
}
