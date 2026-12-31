package com.setupsworks.marunthagam.modules.accounting.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

/** The id is the client's, so a repeat returns the first entry. */
public record CashEntryRequest(@NotNull UUID id, @NotBlank String type,
        @NotNull(message = "Enter the date.") @PastOrPresent(message = "Enter a date that is not in the future.") LocalDate date,
        @NotNull(message = "Choose a ledger.") UUID accountId,
        @NotNull(message = "Choose a cash or bank ledger.") UUID moneyId,
        @NotBlank(message = "Enter an amount.") @Size(max = 16) String amount, @Size(max = 200) String narration) {
}
