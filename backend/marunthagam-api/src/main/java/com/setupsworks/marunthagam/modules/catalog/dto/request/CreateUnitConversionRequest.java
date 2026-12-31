package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Factor: up to 11 whole digits and 3 decimals, like every quantity; the service checks it is above 1. */
@Schema(name = "NewUnitConversionRequest")
public record CreateUnitConversionRequest(
        @NotNull(message = "Choose the larger unit.") UUID fromUnitId,
        @NotNull(message = "Choose the smaller unit.") UUID toUnitId,
        @NotBlank(message = FACTOR_MESSAGE) @Pattern(regexp = FACTOR, message = FACTOR_MESSAGE) String factor) {

    static final String FACTOR = "\\s*\\d{1,11}(\\.\\d{1,3})?\\s*";
    static final String FACTOR_MESSAGE = "Enter a number above 1, with up to 3 decimals.";
}
