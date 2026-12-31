package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PaymentGateway")
public record PaymentGatewayResponse(boolean connected, boolean enabled, String keyId, Instant lastOkAt,
        String lastError,
        @Schema(description = "Path Razorpay calls about payments; null until switched on") String webhookPath,
        @Schema(description = "When Razorpay last called with a good signature") Instant webhookLastAt) {
}
