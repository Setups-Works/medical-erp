package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;

import com.setupsworks.marunthagam.modules.catalog.dto.response.UnitConversionResponse.ConversionUnit;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UnitConversionList")
public record UnitConversionListResponse(List<UnitConversionResponse> items, List<Chain> chains) {

    /** One chain from its largest unit down, with the factor of each step and from the first to the last unit. */
    @Schema(name = "UnitConversionChain")
    public record Chain(List<ConversionUnit> units, List<String> factors, String total) {
    }
}
