package com.setupsworks.marunthagam.modules.payment.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.CollectionRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "CollectionEntryRequest")
public record CollectionEntryRequest(@NotNull UUID lineId,
        @NotNull @Pattern(regexp = "^[0-9]{1,14}(\\.[0-9]{1,4})?$",
                message = "Enter an amount above 0, with up to 4 decimals.") String amount,
        @NotNull LocalDate collectedOn, @Size(max = CollectionRules.REFERENCE_MAX) String reference,
        @Size(max = CollectionRules.ENTRY_NOTE_MAX) String note) {
}
