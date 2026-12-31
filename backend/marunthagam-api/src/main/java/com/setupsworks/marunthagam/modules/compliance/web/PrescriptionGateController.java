package com.setupsworks.marunthagam.modules.compliance.web;

import com.setupsworks.marunthagam.modules.compliance.api.PrescriptionGate;
import com.setupsworks.marunthagam.modules.compliance.api.PrescriptionGate.Decision;
import com.setupsworks.marunthagam.modules.compliance.dto.request.PrescriptionGateRequest;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Does this bill need a prescription, and does the one given satisfy it (POS-06)? Read-only: nothing is saved.
 * Needs {@code compliance.prescription.link}; tenant from the token only.
 */
@RestController
@RequestMapping(path = "/api/v1/compliance/prescription-gate", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("compliance.prescription.link")
@Tag(name = "Prescription gate", description = "No prescription, no sale: what a bill needs before it can be posted.")
class PrescriptionGateController {

    private final PrescriptionGate gate;

    PrescriptionGateController(PrescriptionGate gate) {
        this.gate = gate;
    }

    @Operation(operationId = "checkPrescriptionGate", summary = "Which medicines in a bill need a prescription, and is it satisfied",
            description = "A medicine needs a prescription when its own prescription flag or its drug schedule's rule says "
                    + "so. A medicine whose rule is not confirmed is listed in unconfirmed and never blocks. The prescription "
                    + "must exist in this business, belong to the billing branch and not be linked to another sale; when the "
                    + "business turned the validity setting on it must also be no older than validityDays.")
    @PostMapping("/check")
    Decision check(@Valid @RequestBody PrescriptionGateRequest request) {
        return gate.check(request.branchId(), request.itemIds(), request.prescriptionId(), request.invoiceId());
    }
}
