package com.setupsworks.marunthagam.modules.tenancy.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.tenancy.service.DataHealthService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Data health")
@RestController
@RequestMapping(path = "/api/v1/data-health", produces = MediaType.APPLICATION_JSON_VALUE)
class DataHealthController {

    private final DataHealthService service;

    DataHealthController(DataHealthService service) {
        this.service = service;
    }

    @Operation(summary = "Run the data health checks", description = "Read only. Needs audit.datahealth.view.")
    @GetMapping
    DataHealthService.Report runDataHealth() {
        return service.run();
    }
}
