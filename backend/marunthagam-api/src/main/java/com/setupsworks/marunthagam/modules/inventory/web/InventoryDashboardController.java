package com.setupsworks.marunthagam.modules.inventory.web;

import com.setupsworks.marunthagam.modules.inventory.dto.response.InventoryDashboardResponse;
import com.setupsworks.marunthagam.modules.inventory.service.InventoryDashboardService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Inventory dashboard (DSH-04, {@code inventory.dashboard.view}). */
@RestController
@RequestMapping(path = "/api/v1/dashboard/inventory", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Inventory dashboard", description = "Headline stock numbers for the inventory dashboard.")
class InventoryDashboardController {

    private final InventoryDashboardService service;

    InventoryDashboardController(InventoryDashboardService service) {
        this.service = service;
    }

    @Operation(summary = "Inventory dashboard tiles",
            description = "Tiles STOCK_VALUE (4-decimal text), NEAR_EXPIRY and EXPIRED (batch counts as text) are AVAILABLE "
                    + "with a value; a tenant with no stock shows 0. Stock value uses the unconfirmed batch-cost "
                    + "valuation (qty x landed cost, else purchase rate); near expiry uses meno.inventory.near-expiry-days "
                    + "(default 90, to confirm). LOW_STOCK is AVAILABLE: the medicines (per branch) with a reorder level "
                    + "that are at or below it, out-of-stock ones included (the same rule as GET /stock/low-stock view "
                    + "LOW = low + out, summed over all branches; builder's choice, Prakalya to confirm whether out of "
                    + "stock is counted separately). DEAD_STOCK counts the medicines (per branch) that GET "
                    + "/stock/non-moving calls dead; PENDING_GRNS the purchase order lines still to come. value is always a decimal string, never a number.")
    @ApiResponse(responseCode = "200", description = "The dashboard tiles")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @RequiresPermission("inventory.dashboard.view")
    @GetMapping
    InventoryDashboardResponse getInventoryDashboard() {
        return service.get();
    }
}
