package com.setupsworks.marunthagam.modules.crm.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.crm.service.ComplaintService;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "CRM")
@RestController
@RequestMapping(path = "/api/v1/crm/complaints", produces = MediaType.APPLICATION_JSON_VALUE)
class ComplaintController {

    private final ComplaintService service;

    ComplaintController(ComplaintService service) {
        this.service = service;
    }

    @GetMapping
    ComplaintService.Book getComplaints() {
        return service.book();
    }

    @PostMapping
    ComplaintService.Book saveComplaint(@Valid @RequestBody ComplaintService.Save body) {
        return service.save(body);
    }
}
