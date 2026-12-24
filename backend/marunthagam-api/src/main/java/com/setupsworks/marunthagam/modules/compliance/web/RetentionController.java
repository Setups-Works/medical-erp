package com.setupsworks.marunthagam.modules.compliance.web;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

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

import com.setupsworks.marunthagam.modules.compliance.service.RetentionService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Data retention")
@RestController
@RequestMapping(path = "/api/v1/compliance/retention", produces = MediaType.APPLICATION_JSON_VALUE)
class RetentionController {

    @Schema(name = "RetentionPolicyRequest")
    record PolicyRequest(@Min(1) @Max(30) int keepYears, boolean legalHold) {
    }

    @Schema(name = "DeletionOpenRequest")
    record OpenRequest(@NotNull(message = "Choose the customer.") UUID customerId, @Size(max = 500) String note) {
    }

    @Schema(name = "DeletionDecisionRequest")
    record DecisionRequest(boolean done, @Size(max = 500) String note) {
    }

    private final RetentionService service;

    RetentionController(RetentionService service) {
        this.service = service;
    }

    @Operation(summary = "Retention periods and deletion requests")
    @GetMapping
    RetentionService.Overview getRetention() {
        return service.overview();
    }

    @Operation(summary = "Set a record type's period and legal hold")
    @PutMapping(path = "/policies/{code}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveRetentionPolicy(@PathVariable String code, @Valid @RequestBody PolicyRequest r) {
        service.savePolicy(code, r.keepYears(), r.legalHold());
    }

    @Operation(summary = "Record a patient's deletion request")
    @PostMapping(path = "/requests", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    void openDeletionRequest(@Valid @RequestBody OpenRequest r) {
        service.open(r.customerId(), r.note());
    }

    @Operation(summary = "Complete or refuse a deletion request")
    @PostMapping(path = "/requests/{id}/decision", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void decideDeletionRequest(@PathVariable UUID id, @Valid @RequestBody DecisionRequest r) {
        service.decide(id, r.done(), r.note());
    }
}
