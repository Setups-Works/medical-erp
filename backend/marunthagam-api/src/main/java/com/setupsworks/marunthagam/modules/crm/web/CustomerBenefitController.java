package com.setupsworks.marunthagam.modules.crm.web;

import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.crm.service.CustomerBenefitService;

import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "CRM")
@RestController
@RequestMapping(path = "/api/v1/crm/customers", produces = MediaType.APPLICATION_JSON_VALUE)
class CustomerBenefitController {

    private final CustomerBenefitService service;

    CustomerBenefitController(CustomerBenefitService service) {
        this.service = service;
    }

    @GetMapping("/{partyId}/benefits")
    CustomerBenefitService.View getCustomerBenefits(@PathVariable UUID partyId) {
        return service.benefits(partyId);
    }
}
