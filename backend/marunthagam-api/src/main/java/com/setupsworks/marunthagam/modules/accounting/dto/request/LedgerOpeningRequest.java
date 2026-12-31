package com.setupsworks.marunthagam.modules.accounting.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** An amount of 0 clears the opening balance. */
@Schema(name = "OpeningRequest")
public record LedgerOpeningRequest(@NotBlank(message = "Enter an amount.") @Size(max = 16) String amount,
        @Size(max = 2) String side) {
}
