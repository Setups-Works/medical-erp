package com.setupsworks.marunthagam.modules.accounting.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@Schema(name = "AdvanceTaxPaymentRequest", description = "id: made by the client; sending the same payment again stores it once")
public record AdvanceTaxPaymentRequest(@NotNull(message = "The payment needs an id.") UUID id,
        @NotNull(message = "Choose a PAN.")
        @Pattern(regexp = AdvanceTaxEstimateRequest.PAN, message = "Choose a PAN.") String pan,
        @NotNull(message = "Choose a tax year from the list.") Integer taxYear,
        @NotNull(message = "Choose the date it was paid.") LocalDate paidOn,
        @NotNull(message = "Enter an amount above 0.") @Pattern(regexp = AdvanceTaxEstimateRequest.MONEY,
                message = AdvanceTaxEstimateRequest.MONEY_MESSAGE) String amount,
        @Pattern(regexp = "^[A-Za-z0-9/-]{0,40}$", message = "Use letters, digits, / and - only, up to 40.")
        String challanNo) {
}
