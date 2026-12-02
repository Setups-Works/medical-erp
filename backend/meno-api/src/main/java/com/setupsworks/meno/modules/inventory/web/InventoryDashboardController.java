package com.setupsworks.meno.modules.inventory.web;

import com.setupsworks.meno.modules.inventory.service.InventoryDashboardService;
import com.setupsworks.meno.modules.inventory.service.InventoryDashboardService.InventoryDashboard;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Inventory dashboard (DSH-04, {@code inventory.dashboard.view}). Permission is checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/dashboard/inventory", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Inventory dashboard", description = "Headline stock numbers for the inventory dashboard.")
class InventoryDashboardController {

    private final InventoryDashboardService service;

    InventoryDashboardController(InventoryDashboardService service) {
        this.service = service;
    }

    @Operation(summary = "Inventory dashboard tiles",
            description = "Tiles STOCK_VALUE, LOW_STOCK, NEAR_EXPIRY, EXPIRED, DEAD_STOCK and PENDING_GRNS. While the "
                    + "stock tables don't exist each tile has status NOT_AVAILABLE, a null value and a reason; "
                    + "value is a decimal string once a tile is real, never a number.")
    @ApiResponse(responseCode = "200", description = "The dashboard tiles")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    InventoryDashboard getInventoryDashboard() {
        return service.get();
    }
}
