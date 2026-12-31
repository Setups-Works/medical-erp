package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DeliveryTrackingStep")
public record DeliveryTrackingStepResponse(String status, Instant at) {
}
