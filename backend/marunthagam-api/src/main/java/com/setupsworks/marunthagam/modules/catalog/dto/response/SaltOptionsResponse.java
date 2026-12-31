package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** The units a strength can be given in (platform list, not hard-coded). */
@Schema(name = "SaltOptions")
public record SaltOptionsResponse(List<StrengthUnit> units) {

    @Schema(name = "StrengthUnit")
    public record StrengthUnit(String code, String label) {
    }
}
