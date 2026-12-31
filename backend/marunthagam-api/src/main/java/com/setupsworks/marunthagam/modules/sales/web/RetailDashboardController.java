package com.setupsworks.marunthagam.modules.sales.web;

import com.setupsworks.marunthagam.modules.sales.dto.response.RetailDashboardResponse;
import com.setupsworks.marunthagam.modules.sales.service.RetailDashboardService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Retail dashboard (DSH-02, {@code sales.dashboard.view}).  */
@RestController
@RequestMapping(path = "/api/v1/dashboard/retail", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.dashboard.view")
@Tag(name = "Retail dashboard", description = "Headline counter numbers for the retail dashboard.")
class RetailDashboardController {

    private final RetailDashboardService service;

    RetailDashboardController(RetailDashboardService service) {
        this.service = service;
    }

    @Operation(summary = "Retail dashboard tiles",
            description = "Today's posted retail bills of the branches the person works at: tiles COUNTER_SALES, "
                    + "BILLS_TODAY, COLLECTIONS_BY_MODE, RETURNS and TOP_ITEMS. Money is a decimal string.")
    @ApiResponse(responseCode = "200", description = "The dashboard tiles")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    RetailDashboardResponse getRetailDashboard() {
        return service.get();
    }
}
