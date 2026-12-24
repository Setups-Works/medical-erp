package com.setupsworks.marunthagam.modules.reporting.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.reporting.service.HomeDashboardService;
import com.setupsworks.marunthagam.modules.reporting.service.HomeOverviewService;
import com.setupsworks.marunthagam.modules.reporting.service.HomeOverviewService.HomeOverview;
import com.setupsworks.marunthagam.modules.reporting.service.HomeDashboardService.HomeDashboard;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET /api/v1/dashboard/home (RPT-01, DSH-01, DSH-08, ANX-05). Open to every signed-in person: each widget carries its
 * own permission, so a person simply gets the widgets they may see. Tenant and user come from the token only.
 */
@RestController
@RequestMapping(path = "/api/v1/dashboard/home", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Home dashboard", description = "The widget library (permission-aware), the landing route and the highlights.")
class HomeDashboardController {

    private final HomeDashboardService service;

    private final HomeOverviewService overview;

    HomeDashboardController(HomeDashboardService service, HomeOverviewService overview) {
        this.service = service;
        this.overview = overview;
    }

    @Operation(summary = "Home dashboard: the widgets this person may see, where they land and plain-language highlights",
            description = "Widgets and landing rules are configuration (dashboard_widget, dashboard_landing). A widget without "
                    + "permission is left out; one without data is NOT_AVAILABLE with a reason. Money is 2 dp decimal text. "
                    + "Bill and stock figures cover only the branches the person may use.")
    @ApiResponse(responseCode = "200", description = "The dashboard")
    @ApiResponse(responseCode = "401", description = "Not signed in")
    @GetMapping
    HomeDashboard get() {
        return service.get();
    }

    @Operation(summary = "Home overview for one period and branch: headline figures, the last 7 days and payment modes",
            description = "period is TODAY (default), YESTERDAY, DAYS_7, DAYS_30 or FY. No branchId is every branch. Each "
                    + "figure needs the permission of the matching widget and is left out without it. Receivables and "
                    + "payables are business-wide balances as of now. Money is 2 dp decimal text.")
    @ApiResponse(responseCode = "200", description = "The overview")
    @ApiResponse(responseCode = "400", description = "Unknown period (REPORTING_PERIOD_INVALID)")
    @ApiResponse(responseCode = "401", description = "Not signed in")
    @ApiResponse(responseCode = "404", description = "Not a branch this person may use (REPORTING_BRANCH_NOT_FOUND)")
    @GetMapping("/overview")
    HomeOverview overview(@RequestParam(required = false) UUID branchId,
            @RequestParam(defaultValue = "TODAY") String period) {
        return overview.get(branchId, period);
    }
}
