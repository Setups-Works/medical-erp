package com.setupsworks.marunthagam.modules.compliance.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.api.PrescriptionGate;
import com.setupsworks.marunthagam.modules.compliance.api.PrescriptionGate.Decision;
import com.setupsworks.marunthagam.security.PermissionChecker;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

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
@Tag(name = "Prescription gate", description = "No prescription, no sale: what a bill needs before it can be posted.")
class PrescriptionGateController {

    static final String LINK = "compliance.prescription.link";

    /** {@code invoiceId} is the sale being linked (null for a bill not yet posted). */
    record GateRequest(@NotNull UUID branchId, @NotEmpty @Size(max = 200) List<@NotNull UUID> itemIds, UUID prescriptionId,
            UUID invoiceId) {
    }

    private final PrescriptionGate gate;
    private final PermissionChecker permissions;

    PrescriptionGateController(PrescriptionGate gate, PermissionChecker permissions) {
        this.gate = gate;
        this.permissions = permissions;
    }

    @Operation(operationId = "checkPrescriptionGate", summary = "Which medicines in a bill need a prescription, and is it satisfied",
            description = "A medicine needs a prescription when its own prescription flag or its drug schedule's rule says "
                    + "so. A medicine whose rule is not confirmed is listed in unconfirmed and never blocks. The prescription "
                    + "must exist in this business, belong to the billing branch and not be linked to another sale; when the "
                    + "business turned the validity setting on it must also be no older than validityDays.")
    @PostMapping("/check")
    Decision check(@Valid @RequestBody GateRequest request) {
        permissions.require(LINK);
        return gate.check(request.branchId(), request.itemIds(), request.prescriptionId(), request.invoiceId());
    }
}
