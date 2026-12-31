package com.setupsworks.marunthagam.modules.payment.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record BankAccountUpdateRequest(
        @NotBlank(message = "Enter the account holder's name.") @Size(max = 200) String holderName,
        @NotNull Boolean active) {
}
