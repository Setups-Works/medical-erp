package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code factor} is exact decimal text without trailing zeros. */
@Schema(name = "UnitConversion")
public record UnitConversionResponse(UUID id, ConversionUnit fromUnit, ConversionUnit toUnit, String factor,
        Instant updatedAt, long version) {

    @Schema(name = "ConversionUnit")
    public record ConversionUnit(UUID id, String code, String name) {
    }
}
