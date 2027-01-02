package com.setupsworks.marunthagam.modules.inventory.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.dto.request.MovementDirection;
import com.setupsworks.marunthagam.modules.inventory.dto.response.MovementPageResponse;
import com.setupsworks.marunthagam.modules.inventory.service.StockMovementService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Stock movement history (/inventory/movements, INV-02 + RPT-04, {@code inventory.stock.view}). */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/stock/movements", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock movements", description = "The movement ledger of a period, newest first.")
class StockMovementController {

    private final StockMovementService service;

    StockMovementController(StockMovementService service) {
        this.service = service;
    }

    @Operation(summary = "Stock movements of a period (page of ledger rows with a summary)",
            description = "from / to (yyyy-MM-dd) are Asia/Kolkata pharmacy days, both included. With neither, the "
                    + "period is the last 30 days (configurable) ending today; with one, the other is derived. from "
                    + "after to, or a period longer than meno.inventory.movement-max-range-days (default 366), is "
                    + "400 INVENTORY_DATE_RANGE_INVALID. type is one of the movement types sent back in `types` "
                    + "(otherwise 400 INVENTORY_MOVEMENT_TYPE_INVALID); direction IN / OUT / ALL (default) filters by "
                    + "the sign of the quantity; itemId limits to one medicine; q (2+ characters) searches medicine "
                    + "name, code and batch number; branchId limits to one branch. Newest first. qtyChange is signed "
                    + "4-decimal text; summary covers the whole filtered set (outQty is positive, netQty = inQty - "
                    + "outQty). sourceNo is the document number when the source is a stock adjustment, else null "
                    + "(builder's rules, Prakalya to confirm).")
    @ApiResponse(responseCode = "200", description = "One page of movements, the period, the types and the summary")
    @ApiResponse(responseCode = "400", description = "INVENTORY_DATE_RANGE_INVALID, INVENTORY_MOVEMENT_TYPE_INVALID, "
            + "INVENTORY_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_ITEM_NOT_FOUND, INVENTORY_BRANCH_NOT_FOUND (also "
            + "another tenant's)")
    @RequiresPermission("inventory.stock.view")
    @GetMapping
    MovementPageResponse movements(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) @Size(max = 30) String type,
            @RequestParam(defaultValue = "ALL") MovementDirection direction,
            @RequestParam(required = false) UUID itemId,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(from, to, type, direction, itemId, q, branchId, page, size);
    }
}
