package com.setupsworks.marunthagam.modules.accounting.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;

public record InterestNoteRequest(@NotNull(message = "Choose the customer.") UUID customerId, UUID branchId,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf, @Size(max = 200) String narration) {
}
