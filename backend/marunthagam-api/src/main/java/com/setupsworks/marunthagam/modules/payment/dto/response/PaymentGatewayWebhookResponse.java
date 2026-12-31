package com.setupsworks.marunthagam.modules.payment.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code secret} is never shown again. */
@Schema(name = "PaymentGatewayWebhook")
public record PaymentGatewayWebhookResponse(String path, String secret) {

    /** Never the secret. */
    @Override
    public String toString() {
        return "PaymentGatewayWebhookResponse[path=" + path + "]";
    }
}
