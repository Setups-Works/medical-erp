package com.setupsworks.meno.modules.purchase.web;

import com.setupsworks.meno.modules.purchase.service.PurchaseDashboardService;
import com.setupsworks.meno.modules.purchase.service.PurchaseDashboardService.PurchaseDashboard;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Purchase dashboard (PUR-12, {@code purchase.dashboard.view}). Permission is checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/dashboard/purchase", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Purchase dashboard", description = "Headline purchase numbers for the purchase dashboard.")
class PurchaseDashboardController {

    private final PurchaseDashboardService service;

    PurchaseDashboardController(PurchaseDashboardService service) {
        this.service = service;
    }

    @Operation(summary = "Purchase dashboard tiles",
            description = "Tiles OPEN_POS, PENDING_GRNS, PAYABLES_DUE and PRICE_CHANGES. While purchase orders, goods "
                    + "received notes and supplier payments don't exist each tile has status NOT_AVAILABLE, a null "
                    + "value and a reason; value is a decimal string once a tile is real, never a number.")
    @ApiResponse(responseCode = "200", description = "The dashboard tiles")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    PurchaseDashboard getPurchaseDashboard() {
        return service.get();
    }
}
