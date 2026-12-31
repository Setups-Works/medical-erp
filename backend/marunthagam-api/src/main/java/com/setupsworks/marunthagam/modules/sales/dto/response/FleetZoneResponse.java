package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import com.fasterxml.jackson.annotation.JsonFormat;

@Schema(name = "FleetZone")
public record FleetZoneResponse(UUID id, String name, List<String> pincodes,
        @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal charge,
        @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal freeFrom, boolean active,
        long version) {
}
