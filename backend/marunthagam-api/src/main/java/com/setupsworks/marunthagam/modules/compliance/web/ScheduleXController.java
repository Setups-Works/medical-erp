package com.setupsworks.marunthagam.modules.compliance.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.compliance.service.ScheduleXService;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "Statutory registers")
@RestController
@RequestMapping(path = "/api/v1/compliance/schedule-x", produces = MediaType.APPLICATION_JSON_VALUE)
class ScheduleXController {

    private final ScheduleXService service;

    ScheduleXController(ScheduleXService service) {
        this.service = service;
    }

    @GetMapping
    ScheduleXService.Records getScheduleXRecords() {
        return service.records();
    }

    @PostMapping("/copies")
    ScheduleXService.Records keepScheduleXCopy(@Valid @RequestBody ScheduleXService.CopyRequest body) {
        return service.keepCopy(body);
    }
}
