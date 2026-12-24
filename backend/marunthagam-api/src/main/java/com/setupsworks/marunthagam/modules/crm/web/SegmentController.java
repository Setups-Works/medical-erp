package com.setupsworks.marunthagam.modules.crm.web;

import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.crm.service.SegmentService;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "CRM")
@RestController
@RequestMapping(path = "/api/v1/crm/segments", produces = MediaType.APPLICATION_JSON_VALUE)
class SegmentController {

    private final SegmentService service;

    SegmentController(SegmentService service) {
        this.service = service;
    }

    @GetMapping
    SegmentService.Listing listCustomerSegments() {
        return service.list();
    }

    @PostMapping
    SegmentService.View saveCustomerSegment(@Valid @RequestBody SegmentService.Save body) {
        return service.save(body);
    }

    @GetMapping("/{id}/members")
    SegmentService.Members listSegmentMembers(@PathVariable UUID id) {
        return service.members(id);
    }
}
