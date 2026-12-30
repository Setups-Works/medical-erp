package com.setupsworks.marunthagam.modules.catalog.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Only the factor can change. Limits as in {@link CreateUnitConversionRequest}. */
@Schema(name = "UnitConversionFactorRequest")
public record UpdateUnitConversionRequest(
        @NotBlank(message = CreateUnitConversionRequest.FACTOR_MESSAGE)
        @Pattern(regexp = CreateUnitConversionRequest.FACTOR, message = CreateUnitConversionRequest.FACTOR_MESSAGE)
        String factor) {
}
