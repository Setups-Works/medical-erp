package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

import com.fasterxml.jackson.annotation.JsonFormat;

@Schema(name = "DeliveryTracking")
public record DeliveryTrackingResponse(String businessName, String shopPhone, long orderNumber, String status, List<DeliveryTrackingStepResponse> steps,
        String riderName, @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal amountToPay,
        String mapUrl, Instant locationAt, long refreshSeconds) {
}
