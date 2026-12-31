package com.setupsworks.marunthagam.modules.compliance.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.compliance.dto.request.HealthRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.request.HealthViewRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.response.HealthResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.HealthSavedResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.HealthStatusResponse;
import com.setupsworks.marunthagam.modules.compliance.service.CustomerHealthService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Purpose-logged health notes of a retail customer (PTY-02). Tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/customers/{customerId}/health", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("compliance.patient.read")
@Tag(name = "Customer health notes", description = "Restricted: encrypted, every read needs a purpose.")
class CustomerHealthController {

    private final CustomerHealthService service;

    CustomerHealthController(CustomerHealthService service) {
        this.service = service;
    }

    @Operation(summary = "Whether health notes are recorded, and the gender choices (no values)")
    @ApiResponse(responseCode = "200", description = "Status")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_CUSTOMER_NOT_FOUND")
    @GetMapping
    HealthStatusResponse customerHealthStatus(@PathVariable UUID customerId) {
        return service.status(customerId);
    }

    @Operation(summary = "Read the health notes for a stated purpose (the read is logged)")
    @ApiResponse(responseCode = "200", description = "The values; all null when nothing is recorded")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_CUSTOMER_NOT_FOUND")
    @PostMapping(path = "/view", consumes = MediaType.APPLICATION_JSON_VALUE)
    HealthResponse viewCustomerHealth(@PathVariable UUID customerId, @Valid @RequestBody HealthViewRequest r) {
        return service.read(customerId, r.purpose());
    }

    @Operation(summary = "The customer withdraws consent: the health notes are erased")
    @ApiResponse(responseCode = "204", description = "Erased")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_HEALTH_NOT_FOUND")
    @RequiresPermission("compliance.patient.manage")
    @DeleteMapping
    ResponseEntity<Void> withdrawCustomerHealthConsent(@PathVariable UUID customerId) {
        service.withdrawConsent(customerId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Record or change the health notes", description = "If-Match once something is recorded. The first save needs consent = true.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "400", description = "COMPLIANCE_GENDER_INVALID, COMPLIANCE_BIRTH_YEAR_INVALID, COMPLIANCE_BIRTH_DATE_INVALID, COMPLIANCE_ABHA_INVALID")
    @ApiResponse(responseCode = "422", description = "COMPLIANCE_CONSENT_REQUIRED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "503", description = "COMPLIANCE_VAULT_NOT_CONFIGURED")
    @RequiresPermission("compliance.patient.manage")
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    HealthSavedResponse saveCustomerHealth(@PathVariable UUID customerId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody HealthRequest r) {
        Long version = ifMatch == null || ifMatch.isBlank() ? null : Versions.fromIfMatch(ifMatch);
        return new HealthSavedResponse(service.save(customerId, r, version));
    }
}
