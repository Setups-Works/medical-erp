package com.setupsworks.marunthagam.modules.crm.web;

import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.crm.service.FollowUpService;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "CRM")
@RestController
@RequestMapping(path = "/api/v1/crm/follow-ups", produces = MediaType.APPLICATION_JSON_VALUE)
class FollowUpController {

    private final FollowUpService service;

    FollowUpController(FollowUpService service) {
        this.service = service;
    }

    @GetMapping
    FollowUpService.Listing listFollowUps() {
        return service.list();
    }

    @PostMapping
    FollowUpService.Listing addFollowUp(@Valid @RequestBody FollowUpService.Create body) {
        return service.add(body);
    }

    @PostMapping("/{id}/done")
    FollowUpService.Listing closeFollowUp(@PathVariable UUID id) {
        return service.done(id);
    }
}
