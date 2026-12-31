package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.math.BigDecimal;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import com.fasterxml.jackson.annotation.JsonFormat;

@Schema(name = "DeliveryRider")
public record DeliveryRiderResponse(UUID id, String name, String phone, boolean active,
        @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal cashHeld, String shiftName,
        Boolean onShift) {
}
