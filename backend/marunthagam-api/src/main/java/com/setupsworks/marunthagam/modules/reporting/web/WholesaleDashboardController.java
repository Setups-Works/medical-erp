package com.setupsworks.marunthagam.modules.reporting.web;

import com.setupsworks.marunthagam.modules.reporting.service.WholesaleDashboardService;
import com.setupsworks.marunthagam.modules.reporting.service.WholesaleDashboardService.WholesaleDashboard;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Wholesale dashboard (DSH-03, {@code sales.wholesale.view}). Permission is checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/dashboard/wholesale", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Wholesale dashboard", description = "Headline numbers for a distributor.")
class WholesaleDashboardController {

    private final WholesaleDashboardService service;

    WholesaleDashboardController(WholesaleDashboardService service) {
        this.service = service;
    }

    @Operation(summary = "Wholesale dashboard tiles, receivables, credit breaches, salesmen and top customers",
            description = "SALES_TODAY, BILLS_TODAY, SALES_THIS_MONTH, SALESMAN_PERFORMANCE are READY (posted wholesale "
                    + "invoices, India time, before returns). RECEIVABLES and CREDIT_LIMIT_BREACHES are READY with "
                    + "party.outstanding.view (showReceivables / showCreditBreaches true), otherwise left out. "
                    + "ORDERS_BY_STATUS and DISPATCH are NOT_AVAILABLE with a reason until the order and dispatch "
                    + "modules provide their counts. Money is a decimal string (2 places for sales, 4 for balances).")
    @ApiResponse(responseCode = "200", description = "The dashboard")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    WholesaleDashboard getWholesaleDashboard() {
        return service.get();
    }
}
