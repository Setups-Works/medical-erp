package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import com.fasterxml.jackson.annotation.JsonFormat;

@Schema(name = "DeliveryOrder")
public record DeliveryOrderResponse(UUID id, long number, String billNo, String customerName, String phone, String address,
        @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal amount,
        boolean cashOnDelivery, String status, UUID riderId, String riderName, String note, Instant createdAt,
        boolean settled, String zoneName,
        @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal deliveryCharge) {
}
