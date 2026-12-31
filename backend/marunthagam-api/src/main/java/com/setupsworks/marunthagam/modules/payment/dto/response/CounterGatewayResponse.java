package com.setupsworks.marunthagam.modules.payment.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CounterGateway")
public record CounterGatewayResponse(boolean ready, boolean testMode) {
}
