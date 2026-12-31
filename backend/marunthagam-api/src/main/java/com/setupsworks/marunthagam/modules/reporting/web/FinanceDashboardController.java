package com.setupsworks.marunthagam.modules.reporting.web;

import com.setupsworks.marunthagam.modules.reporting.service.FinanceDashboardService;
import com.setupsworks.marunthagam.modules.reporting.service.FinanceDashboardService.FinanceDashboard;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Financial dashboard (DSH-05, {@code finance.reports.view}). Permission is checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/dashboard/finance", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Financial dashboard", description = "Money headline numbers for the owner and the accountant.")
class FinanceDashboardController {

    private final FinanceDashboardService service;

    FinanceDashboardController(FinanceDashboardService service) {
        this.service = service;
    }

    @Operation(summary = "Financial dashboard tiles and this month's sales by payment mode")
    @ApiResponse(responseCode = "200", description = "The dashboard")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    FinanceDashboard getFinanceDashboard() {
        return service.get();
    }
}
