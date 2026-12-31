package com.setupsworks.marunthagam.modules.platform.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.service.PlatformAnalyticsService;
import com.setupsworks.marunthagam.modules.platform.service.PlatformAnalyticsService.Analytics;
import com.setupsworks.marunthagam.modules.platform.service.SupportSessionService;
import com.setupsworks.marunthagam.modules.platform.service.SupportSessionService.SupportAccess;
import com.setupsworks.marunthagam.modules.platform.service.SupportSessionService.SupportSession;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Platform analytics (DSH-09) and the consent-based support session (PLT-15). Marunthagam staff only. */
@RestController
@RequestMapping(path = "/api/v1/platform", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Platform customers", description = "Marunthagam staff only (ADR-0020): the businesses and the dashboard.")
class SupportAndAnalyticsController {

    private final PlatformAnalyticsService analytics;
    private final SupportSessionService support;

    SupportAndAnalyticsController(PlatformAnalyticsService analytics, SupportSessionService support) {
        this.analytics = analytics;
        this.support = support;
    }

    @Operation(operationId = "platformAnalytics", summary = "Platform analytics",
            description = "Businesses by plan, estimated recurring revenue from plan list prices, usage (invoices, devices, "
                    + "businesses near a limit) and health (suspended, ended or ending plans, stuck set-up, open security alerts). "
                    + "Needs platform.customer.view.")
    @ApiResponse(responseCode = "200", description = "The analytics")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/analytics")
    Analytics analytics() {
        return analytics.analytics();
    }

    @Operation(operationId = "platformSupportAccess", summary = "Has the business allowed Marunthagam support to look?",
            description = "Needs platform.customer.view. True while its owner's support access grant is active.")
    @ApiResponse(responseCode = "200", description = "Whether support may look, and until when")
    @ApiResponse(responseCode = "404", description = "PLATFORM_TENANT_NOT_FOUND")
    @GetMapping("/customers/{id}/support-access")
    SupportAccess supportAccess(@PathVariable UUID id) {
        return support.state(id);
    }

    @Operation(operationId = "platformOpenSupportSession", summary = "Open a read-only support session",
            description = "Needs platform.support.start. Only while the owner's grant is active. Returns a short token for that "
                    + "business that can only read, and every call it makes is recorded for the owner.")
    @ApiResponse(responseCode = "200", description = "The session token")
    @ApiResponse(responseCode = "404", description = "PLATFORM_TENANT_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "SUPPORT_ACCESS_NOT_GRANTED")
    @PostMapping("/customers/{id}/support-session")
    SupportSession openSession(@PathVariable UUID id) {
        return support.open(id);
    }
}
