package com.setupsworks.marunthagam.modules.payment.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@Schema(name = "CounterPaymentRequest")
public record CounterPaymentRequest(@NotNull UUID branchId,
        @NotNull @Pattern(regexp = "\\d{1,9}(\\.\\d{1,2})?", message = "Enter an amount with up to 2 decimals.") String amount) {
}
