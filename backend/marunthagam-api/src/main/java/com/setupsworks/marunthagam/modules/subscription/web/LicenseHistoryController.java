package com.setupsworks.marunthagam.modules.subscription.web;

import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.subscription.service.LicenseHistoryService;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "License")
@RestController
@RequestMapping(path = "/api/v1/license/history", produces = MediaType.APPLICATION_JSON_VALUE)
class LicenseHistoryController {

    @Schema(name = "LicenseHistory")
    record LicenseHistory(List<LicenseHistoryService.Entry> items) {
    }

    private final LicenseHistoryService service;

    LicenseHistoryController(LicenseHistoryService service) {
        this.service = service;
    }

    @GetMapping
    LicenseHistory getLicenseHistory() {
        return new LicenseHistory(service.history());
    }
}
