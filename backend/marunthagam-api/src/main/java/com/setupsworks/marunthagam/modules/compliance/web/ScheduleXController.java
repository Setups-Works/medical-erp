package com.setupsworks.marunthagam.modules.compliance.web;

import com.setupsworks.marunthagam.modules.compliance.dto.request.ScheduleXCopyRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.response.ScheduleXRecordsResponse;
import com.setupsworks.marunthagam.modules.compliance.service.ScheduleXService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Statutory registers")
@RestController
@RequestMapping(path = "/api/v1/compliance/schedule-x", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("compliance.register.view")
class ScheduleXController {

    private final ScheduleXService service;

    ScheduleXController(ScheduleXService service) {
        this.service = service;
    }

    @GetMapping
    ScheduleXRecordsResponse getScheduleXRecords() {
        return service.records();
    }

    @RequiresPermission("compliance.register.manage")
    @PostMapping("/copies")
    ScheduleXRecordsResponse keepScheduleXCopy(@Valid @RequestBody ScheduleXCopyRequest body) {
        return service.keepCopy(body);
    }
}
