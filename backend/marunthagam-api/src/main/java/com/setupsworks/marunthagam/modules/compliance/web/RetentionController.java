package com.setupsworks.marunthagam.modules.compliance.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.dto.request.DeletionDecisionRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.request.DeletionOpenRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.request.RetentionPolicyRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.response.RetentionOverviewResponse;
import com.setupsworks.marunthagam.modules.compliance.service.RetentionService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Data retention")
@RestController
@RequestMapping(path = "/api/v1/compliance/retention", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("compliance.retention.view")
class RetentionController {

    private final RetentionService service;

    RetentionController(RetentionService service) {
        this.service = service;
    }

    @Operation(summary = "Retention periods and deletion requests")
    @GetMapping
    RetentionOverviewResponse getRetention() {
        return service.overview();
    }

    @Operation(summary = "Set a record type's period and legal hold")
    @RequiresPermission("compliance.retention.manage")
    @PutMapping(path = "/policies/{code}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveRetentionPolicy(@PathVariable String code, @Valid @RequestBody RetentionPolicyRequest r) {
        service.savePolicy(code, r);
    }

    @Operation(summary = "Record a patient's deletion request")
    @RequiresPermission("compliance.retention.manage")
    @PostMapping(path = "/requests", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    void openDeletionRequest(@Valid @RequestBody DeletionOpenRequest r) {
        service.open(r);
    }

    @Operation(summary = "Complete or refuse a deletion request")
    @RequiresPermission("compliance.retention.manage")
    @PostMapping(path = "/requests/{id}/decision", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void decideDeletionRequest(@PathVariable UUID id, @Valid @RequestBody DeletionDecisionRequest r) {
        service.decide(id, r);
    }
}
