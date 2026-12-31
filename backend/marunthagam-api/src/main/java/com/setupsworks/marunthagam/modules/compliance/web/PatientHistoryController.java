package com.setupsworks.marunthagam.modules.compliance.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.dto.response.PatientHistoryResponse;
import com.setupsworks.marunthagam.modules.compliance.service.PatientHistoryService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Patient prescription history (CMP-08). Permissions and consent are checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/customers/{customerId}/prescription-history", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("compliance.patient.read")
@Tag(name = "Patient history", description = "A retail customer's prescription history, only while their consent is on record, for a recorded purpose.")
class PatientHistoryController {

    private final PatientHistoryService service;

    PatientHistoryController(PatientHistoryService service) {
        this.service = service;
    }

    @Operation(operationId = "getPatientPrescriptionHistory", summary = "The customer's prescriptions (minimum data) while consent is on record",
            description = "Needs compliance.patient.read and compliance.prescription.view. purpose is one of DISPENSING, CUSTOMER_REQUEST, LEGAL_INSPECTION, PHARMACY_AUDIT, OTHER (400 COMPLIANCE_ACCESS_PURPOSE_INVALID). Without consent on record the answer is consentRecorded=false and no items, and nothing is logged. Each prescription shown gets an access event and an audit entry. 404 COMPLIANCE_CUSTOMER_NOT_FOUND.")
    @GetMapping
    PatientHistoryResponse history(@PathVariable UUID customerId, @RequestParam String purpose, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.history(customerId, purpose, page, size);
    }
}
