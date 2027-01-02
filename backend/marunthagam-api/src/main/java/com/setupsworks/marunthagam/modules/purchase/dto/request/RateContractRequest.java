package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Decimal text as typed: blank means not agreed. */
@Schema(name = "ContractRequest")
public record RateContractRequest(@NotNull(message = "Choose a medicine.") UUID itemId,
        @Size(max = 14) String agreedRate, @Size(max = 6) String discountPct, @Size(max = 10) String schemeBuy,
        @Size(max = 10) String schemeFree, Integer creditDays,
        @NotNull(message = "Enter the start date.") LocalDate validFrom, LocalDate validTo,
        @Size(max = 200) String notes) {
}
