package com.setupsworks.marunthagam.modules.accounting.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@Schema(name = "AdvanceTaxEstimateRequest", description = "taxDeducted: tax others deduct or collect (TDS, TCS) in the year")
public record AdvanceTaxEstimateRequest(
        @NotNull(message = "Choose a PAN.") @Pattern(regexp = PAN, message = "Choose a PAN.") String pan,
        @NotNull(message = "Choose a tax year from the list.") Integer taxYear,
        @NotNull(message = "Choose how the business pays tax.")
        @Pattern(regexp = "^(REGULAR|PRESUMPTIVE)$", message = "Choose how the business pays tax.") String scheme,
        @NotNull(message = MONEY_MESSAGE) @Pattern(regexp = MONEY, message = MONEY_MESSAGE) String estimatedTax,
        @Pattern(regexp = MONEY, message = MONEY_MESSAGE) String taxDeducted) {

    static final String PAN = "^[A-Z]{5}[0-9]{4}[A-Z]$";
    static final String MONEY = "^\\d{1,14}(\\.\\d{1,2})?$";
    static final String MONEY_MESSAGE = "Enter an amount like 2500 or 2500.50.";
}
