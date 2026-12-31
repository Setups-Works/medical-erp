package com.setupsworks.marunthagam.modules.crm.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.crm.service.CrmDashboardService;

import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "CRM")
@RestController
@RequestMapping(path = "/api/v1/crm/dashboard", produces = MediaType.APPLICATION_JSON_VALUE)
class CrmDashboardController {

    private final CrmDashboardService service;

    CrmDashboardController(CrmDashboardService service) {
        this.service = service;
    }

    @GetMapping
    CrmDashboardService.View getCrmDashboard(@RequestParam(defaultValue = "90") int days) {
        return service.view(days);
    }
}
