package com.setupsworks.marunthagam.modules.platform.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.service.CustomerAdminService.Business;
import com.setupsworks.marunthagam.modules.platform.service.CustomerStatusService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Suspend / resume a business (PLT-15). Marunthagam staff only; platform.customer.manage is checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/platform/customers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Platform customers", description = "Marunthagam staff only (ADR-0020): the businesses and the dashboard.")
class CustomerStatusController {

    record ReasonRequest(@NotBlank(message = "Give a reason.") @Size(max = 300) String reason) {
    }

    private final CustomerStatusService service;

    CustomerStatusController(CustomerStatusService service) {
        this.service = service;
    }

    @Operation(summary = "Suspend a business", description = "Its people are signed out of every call at once; data is kept.")
    @ApiResponse(responseCode = "200", description = "The business, now SUSPENDED")
    @ApiResponse(responseCode = "404", description = "PLATFORM_TENANT_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PLATFORM_CUSTOMER_ALREADY_SUSPENDED")
    @PostMapping(path = "/{id}/suspend", consumes = MediaType.APPLICATION_JSON_VALUE)
    Business suspend(@PathVariable UUID id, @Valid @RequestBody ReasonRequest r) {
        return service.suspend(id, r.reason());
    }

    @Operation(summary = "Resume a suspended business")
    @ApiResponse(responseCode = "200", description = "The business, now ACTIVE")
    @ApiResponse(responseCode = "409", description = "PLATFORM_CUSTOMER_NOT_SUSPENDED")
    @PostMapping(path = "/{id}/resume", consumes = MediaType.APPLICATION_JSON_VALUE)
    Business resume(@PathVariable UUID id, @Valid @RequestBody ReasonRequest r) {
        return service.resume(id, r.reason());
    }
}
