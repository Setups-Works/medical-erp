package com.setupsworks.marunthagam.modules.purchase.web;

import com.setupsworks.marunthagam.modules.purchase.dto.response.PurchaseDashboardResponse;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseDashboardService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Purchase dashboard (PUR-12, {@code purchase.dashboard.view}). Permission is checked here. */
@RestController
@RequestMapping(path = "/api/v1/dashboard/purchase", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Purchase dashboard", description = "Headline purchase numbers for the purchase dashboard.")
@RequiresPermission("purchase.dashboard.view")
class PurchaseDashboardController {

    private final PurchaseDashboardService service;

    PurchaseDashboardController(PurchaseDashboardService service) {
        this.service = service;
    }

    @Operation(summary = "Purchase dashboard tiles",
            description = "Tiles OPEN_POS, PENDING_GRNS, PAYABLES_DUE and PRICE_CHANGES. OPEN_POS: issued "
                    + "orders with goods still to come; PENDING_GRNS: their open lines; PAYABLES_DUE: owed to suppliers "
                    + "(2 decimals); PRICE_CHANGES: medicines whose last purchase rate differs from the one before. "
                    + "value is always text, never a number.")
    @ApiResponse(responseCode = "200", description = "The dashboard tiles")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    PurchaseDashboardResponse getPurchaseDashboard() {
        return service.get();
    }
}
