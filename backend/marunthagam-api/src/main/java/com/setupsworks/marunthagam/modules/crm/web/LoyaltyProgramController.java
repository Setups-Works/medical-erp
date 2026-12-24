package com.setupsworks.marunthagam.modules.crm.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.crm.service.LoyaltyProgramService;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "CRM")
@RestController
@RequestMapping(path = "/api/v1/crm/loyalty-program", produces = MediaType.APPLICATION_JSON_VALUE)
class LoyaltyProgramController {

    private final LoyaltyProgramService service;

    LoyaltyProgramController(LoyaltyProgramService service) {
        this.service = service;
    }

    @GetMapping
    LoyaltyProgramService.View getLoyaltyProgram() {
        return service.get();
    }

    @PutMapping
    LoyaltyProgramService.View updateLoyaltyProgram(@Valid @RequestBody LoyaltyProgramService.Update body) {
        return service.update(body);
    }
}
