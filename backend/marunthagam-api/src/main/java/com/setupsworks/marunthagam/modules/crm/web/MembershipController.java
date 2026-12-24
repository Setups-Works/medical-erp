package com.setupsworks.marunthagam.modules.crm.web;

import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.crm.service.MembershipService;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "CRM")
@RestController
@RequestMapping(path = "/api/v1/crm/memberships", produces = MediaType.APPLICATION_JSON_VALUE)
class MembershipController {

    private final MembershipService service;

    MembershipController(MembershipService service) {
        this.service = service;
    }

    @GetMapping
    MembershipService.Book getMemberships() {
        return service.book();
    }

    @PostMapping
    MembershipService.Book addMembership(@Valid @RequestBody MembershipService.Join body) {
        return service.join(body);
    }

    @PostMapping("/{id}/cancel")
    MembershipService.Book cancelMembership(@PathVariable UUID id) {
        return service.cancel(id);
    }

    @PostMapping("/plans")
    MembershipService.Book saveMembershipPlan(@Valid @RequestBody MembershipService.SavePlan body) {
        return service.savePlan(body);
    }
}
