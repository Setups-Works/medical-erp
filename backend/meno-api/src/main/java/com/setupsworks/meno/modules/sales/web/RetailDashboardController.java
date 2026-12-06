package com.setupsworks.meno.modules.sales.web;

import com.setupsworks.meno.modules.sales.service.RetailDashboardService;
import com.setupsworks.meno.modules.sales.service.RetailDashboardService.RetailDashboard;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Retail dashboard (DSH-02, {@code sales.dashboard.view}). Permission is checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/dashboard/retail", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Retail dashboard", description = "Headline counter numbers for the retail dashboard.")
class RetailDashboardController {

    private final RetailDashboardService service;

    RetailDashboardController(RetailDashboardService service) {
        this.service = service;
    }

    @Operation(summary = "Retail dashboard tiles",
            description = "Tiles COUNTER_SALES, BILLS_TODAY, COLLECTIONS_BY_MODE, RETURNS and TOP_ITEMS. While sales "
                    + "invoices, collections and returns don't exist each tile has status NOT_AVAILABLE, a null value "
                    + "and a reason; value is a decimal string once a tile is real, never a number.")
    @ApiResponse(responseCode = "200", description = "The dashboard tiles")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    RetailDashboard getRetailDashboard() {
        return service.get();
    }
}
