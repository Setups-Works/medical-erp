package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Unit")
public record UnitResponse(UUID id, String code, String name, boolean allowsDecimal, boolean active, Instant updatedAt,
        long version) {
}
