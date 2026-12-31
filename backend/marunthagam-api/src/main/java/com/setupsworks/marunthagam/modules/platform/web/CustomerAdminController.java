package com.setupsworks.marunthagam.modules.platform.web;

import com.setupsworks.marunthagam.modules.platform.service.CustomerAdminService;
import com.setupsworks.marunthagam.modules.platform.service.CustomerAdminService.BusinessPage;
import com.setupsworks.marunthagam.modules.platform.service.CustomerAdminService.PlatformDashboard;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** /platform dashboard and customer list (PLT-15, DSH-09). Marunthagam staff only; platform.customer.view is checked in the service. */
@RestController
@org.springframework.validation.annotation.Validated
@RequestMapping(path = "/api/v1/platform", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Platform customers", description = "Marunthagam staff only (ADR-0020): the businesses and the dashboard.")
class CustomerAdminController {

    private final CustomerAdminService service;

    CustomerAdminController(CustomerAdminService service) {
        this.service = service;
    }

    @Operation(summary = "Platform dashboard totals")
    @ApiResponse(responseCode = "200", description = "Businesses, users, branches, set-up progress")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/dashboard")
    PlatformDashboard dashboard() {
        return service.dashboard();
    }

    @Operation(summary = "Businesses, newest first (page envelope)",
            description = "q matches name or code; status is ACTIVE or SUSPENDED (omit for both).")
    @ApiResponse(responseCode = "200", description = "One page of businesses with their size and set-up progress")
    @ApiResponse(responseCode = "400", description = "PLATFORM_CUSTOMER_STATUS_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/customers")
    BusinessPage customers(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.customers(q, status, page, size);
    }
}
