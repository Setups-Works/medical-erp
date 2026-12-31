package com.setupsworks.marunthagam.modules.hospital.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.hospital.service.EprescriptionService;
import com.setupsworks.marunthagam.modules.hospital.service.EprescriptionService.Page;
import com.setupsworks.marunthagam.modules.hospital.service.EprescriptionService.Receipt;
import com.setupsworks.marunthagam.modules.hospital.service.EprescriptionService.View;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import tools.jackson.databind.JsonNode;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Prescriptions sent by other programs (INT-07, INT-08), and the counter's work list of them. */
@RestController
@RequestMapping(path = "/api/v1/eprescriptions", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "E-prescriptions", description = "Prescriptions received from clinic software and ABDM integrators.")
class EprescriptionController {

    private static final String NO_CONTROL = "^[^\\p{Cntrl}]*$";

    @Schema(name = "EprescriptionMedicineRequest")
    record MedicineRequest(@NotBlank @Size(max = 200) @Pattern(regexp = NO_CONTROL) String name,
            @DecimalMin(value = "0", inclusive = false) @Digits(integer = 8, fraction = 3) BigDecimal quantity, @Size(max = 300) String instructions) {
    }

    @Schema(name = "EprescriptionRequest")
    record PrescriptionRequest(@NotNull @Pattern(regexp = "EMR|HMIS|ABDM") String source,
            @NotBlank @Size(max = 80) @Pattern(regexp = NO_CONTROL) String externalRef,
            @NotBlank @Size(max = 120) @Pattern(regexp = NO_CONTROL) String patientName, @Min(0) @Max(130) Integer age,
            @Size(max = 20) String gender, @Pattern(regexp = "^$|^\\+?[0-9 -]{8,18}$") String mobile,
            @Pattern(regexp = "^\\d{14}$", message = "An ABHA number is 14 digits.") String abhaNumber,
            @Size(max = 120) String doctorName, @Size(max = 40) String doctorRegistration, LocalDate issuedOn,
            @NotEmpty @Size(max = 100) List<@NotNull @Valid MedicineRequest> medicines) {
    }

    @Schema(name = "EprescriptionDispenseRequest")
    record DispenseRequest(@NotNull(message = "Choose a branch.") UUID branchId, @NotBlank(message = "Enter the bill number.") @Size(max = 40) String billNo) {
    }

    @Schema(name = "EprescriptionRejectRequest")
    record RejectRequest(@NotBlank(message = "Say why.") @Size(max = 200) @Pattern(regexp = NO_CONTROL) String reason) {
    }

    private final EprescriptionService service;

    EprescriptionController(EprescriptionService service) {
        this.service = service;
    }

    @Operation(operationId = "receivePrescription", summary = "Send a prescription; the same source and reference again changes nothing")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Receipt receive(@Valid @RequestBody PrescriptionRequest b) {
        return service.receive(b.source(), b.externalRef().strip(), new EprescriptionService.Content(b.patientName().strip(), b.age(), b.gender(), b.mobile(), b.abhaNumber(),
                b.doctorName(), b.doctorRegistration(), b.issuedOn(), b.medicines().stream().map(m -> new EprescriptionService.Medicine(m.name().strip(), m.quantity(), m.instructions())).toList()));
    }

    @Operation(operationId = "receiveFhirPrescription", summary = "Send a FHIR R4 Bundle of medication requests (ABDM integrators)")
    @PostMapping("/fhir")
    @ResponseStatus(HttpStatus.CREATED)
    Receipt fhir(@RequestBody JsonNode bundle) {
        return service.receiveFhir(bundle);
    }

    @Operation(operationId = "listPrescriptionsReceived", summary = "Received prescriptions by status")
    @GetMapping
    Page list(@RequestParam(defaultValue = "NEW") @Pattern(regexp = "NEW|DISPENSED|REJECTED") String status,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(status, page, size);
    }

    @Operation(operationId = "markPrescriptionDispensed", summary = "Mark dispensed with the bill number")
    @PostMapping("/{id}/dispensed")
    View dispensed(@PathVariable UUID id, @Valid @RequestBody DispenseRequest b) {
        return service.dispensed(id, b.branchId(), b.billNo());
    }

    @Operation(operationId = "rejectPrescription", summary = "Turn a received prescription down")
    @PostMapping("/{id}/reject")
    View reject(@PathVariable UUID id, @Valid @RequestBody RejectRequest b) {
        return service.reject(id, b.reason());
    }
}
