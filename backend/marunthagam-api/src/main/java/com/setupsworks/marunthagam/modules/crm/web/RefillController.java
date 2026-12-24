package com.setupsworks.marunthagam.modules.crm.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.crm.service.RefillService;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "CRM")
@RestController
@RequestMapping(path = "/api/v1/crm/refills", produces = MediaType.APPLICATION_JSON_VALUE)
class RefillController {

    private final RefillService service;

    RefillController(RefillService service) {
        this.service = service;
    }

    @GetMapping
    RefillService.Book getRefills() {
        return service.book();
    }

    @PutMapping
    RefillService.Book updateRefillSettings(@Valid @RequestBody RefillService.Update body) {
        return service.update(body);
    }

    @PostMapping("/send")
    RefillService.Book sendRefillReminders() {
        return service.send();
    }
}
