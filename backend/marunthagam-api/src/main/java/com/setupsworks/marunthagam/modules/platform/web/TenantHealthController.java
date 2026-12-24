package com.setupsworks.marunthagam.modules.platform.web;

import com.setupsworks.marunthagam.modules.platform.service.TenantHealthService;
import com.setupsworks.marunthagam.modules.platform.service.TenantHealthService.Report;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Tenant health (PLT-40). The business's own view: the tenant comes from the token, never from the request. */
@RestController
@RequestMapping(path = "/api/v1/admin/health", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Tenant health", description = "Device sync, failed jobs, e-invoice and e-way queues, licence and backups of the signed-in business.")
class TenantHealthController {

    private final TenantHealthService service;

    TenantHealthController(TenantHealthService service) {
        this.service = service;
    }

    @Operation(summary = "The health of the business", description = "Needs tenancy.health.view. Read only; nothing here changes data.")
    @ApiResponse(responseCode = "200", description = "One check per area, worst status first in 'overall'")
    @ApiResponse(responseCode = "403", description = "Missing tenancy.health.view")
    @GetMapping
    Report health() {
        return service.report();
    }
}
