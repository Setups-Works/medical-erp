package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.math.BigDecimal;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import com.fasterxml.jackson.annotation.JsonFormat;

/** {@code averageMinutes}: from leaving to delivery; null when nothing was delivered. */
@Schema(name = "RiderPerformance")
public record RiderPerformanceResponse(UUID riderId, String name, long delivered, long failed, Long averageMinutes,
        @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal cashCollected,
        @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal cashHeld) {
}
