package com.setupsworks.marunthagam.modules.accounting.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;

/** {@code partyId}: the customer or the supplier record of the business. */
public record ContraRequest(@NotNull(message = "Choose the business.") UUID partyId, UUID branchId,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
        @NotBlank(message = "Enter the amount.") @Size(max = 20) String amount, @Size(max = 200) String narration) {
}
