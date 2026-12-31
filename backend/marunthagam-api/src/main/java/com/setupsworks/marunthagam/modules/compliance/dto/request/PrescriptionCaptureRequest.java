package com.setupsworks.marunthagam.modules.compliance.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;

@Schema(name = "CaptureRequest")
public record PrescriptionCaptureRequest(@NotNull(message = "Choose a branch you work at.") UUID branchId, UUID invoiceId,
        @Size(max = 40, message = "The invoice number must be 40 characters or fewer.") String invoiceNumber,
        @NotBlank(message = "Choose a drug schedule.") @Size(max = 50, message = "The schedule code must be 50 characters or fewer.") String schedule,
        @Size(max = 80, message = "The prescription number must be 80 characters or fewer.") String rxNumber,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate rxDate,
        @NotBlank(message = "Enter the patient name.") @Size(max = 120, message = "The patient name must be 120 characters or fewer.") String patientName,
        UUID doctorId,
        @Size(max = 300, message = "The patient address must be 300 characters or fewer.") String patientAddress,
        @Size(max = 50, message = "A prescription can list at most 50 drugs.") List<@Valid RegisterLineRequest> lines) {
    @AssertTrue(message = "Choose the invoice, or leave the invoice number blank.")
    boolean invoiceReferenceConsistent() {
        return invoiceId != null || invoiceNumber == null || invoiceNumber.isBlank();
    }
}
