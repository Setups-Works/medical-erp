package com.setupsworks.marunthagam.modules.compliance.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAccessPurpose;
import com.setupsworks.marunthagam.modules.compliance.service.CustomerHealthService;
import com.setupsworks.marunthagam.modules.compliance.service.CustomerHealthService.Health;
import com.setupsworks.marunthagam.modules.compliance.service.CustomerHealthService.HealthStatus;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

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
@Tag(name = "Customer health notes", description = "Restricted: encrypted, every read needs a purpose.")
class CustomerHealthController {

    private final CustomerHealthService service;

    CustomerHealthController(CustomerHealthService service) {
        this.service = service;
    }

    record HealthViewRequest(@NotNull(message = "Choose why you are viewing this.") PrescriptionAccessPurpose purpose) {
    }

    record HealthRequest(@Size(max = 50) String gender, Integer birthYear, java.time.LocalDate birthDate,
            @Size(max = 500, message = "Keep the allergy note under 500 characters.") String allergies,
            @Size(max = 500, message = "Keep the long-term conditions under 500 characters.") String chronicConditions,
            @Size(max = 120, message = "Keep the doctor's name under 120 characters.") String regularDoctor,
            @Size(max = 20, message = "An ABHA number has 14 digits.") String abhaNumber, Boolean consent) {
        @Override
        public String toString() {
            return "HealthRequest";
        }
    }

    record HealthSaved(long version) {
    }

    @Operation(summary = "Whether health notes are recorded, and the gender choices (no values)")
    @ApiResponse(responseCode = "200", description = "Status")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_CUSTOMER_NOT_FOUND")
    @GetMapping
    HealthStatus customerHealthStatus(@PathVariable UUID customerId) {
        return service.status(customerId);
    }

    @Operation(summary = "Read the health notes for a stated purpose (the read is logged)")
    @ApiResponse(responseCode = "200", description = "The values; all null when nothing is recorded")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_CUSTOMER_NOT_FOUND")
    @PostMapping(path = "/view", consumes = MediaType.APPLICATION_JSON_VALUE)
    Health viewCustomerHealth(@PathVariable UUID customerId, @Valid @RequestBody HealthViewRequest r) {
        return service.read(customerId, r.purpose());
    }

    @Operation(summary = "The customer withdraws consent: the health notes are erased")
    @ApiResponse(responseCode = "204", description = "Erased")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_HEALTH_NOT_FOUND")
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
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    HealthSaved saveCustomerHealth(@PathVariable UUID customerId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody HealthRequest r) {
        Long version = ifMatch == null || ifMatch.isBlank() ? null : Versions.fromIfMatch(ifMatch);
        return new HealthSaved(service.save(customerId, new CustomerHealthService.HealthInput(r.gender(), r.birthYear(),
                r.birthDate(), r.allergies(), r.chronicConditions(), r.regularDoctor(), r.abhaNumber(), Boolean.TRUE.equals(r.consent())), version));
    }
}
