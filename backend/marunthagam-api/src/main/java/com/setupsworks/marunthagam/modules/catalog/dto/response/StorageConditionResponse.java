package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StorageCondition")
public record StorageConditionResponse(UUID id, String name, BigDecimal minTempC, BigDecimal maxTempC,
        boolean coldChain, boolean active, Instant updatedAt, long version) {
}
