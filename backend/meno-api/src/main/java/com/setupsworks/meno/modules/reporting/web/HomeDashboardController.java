package com.setupsworks.meno.modules.reporting.web;

import com.setupsworks.meno.modules.reporting.service.HomeDashboardService;
import com.setupsworks.meno.modules.reporting.service.HomeDashboardService.HomeDashboard;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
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

    HomeDashboardController(HomeDashboardService service) {
        this.service = service;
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
}
