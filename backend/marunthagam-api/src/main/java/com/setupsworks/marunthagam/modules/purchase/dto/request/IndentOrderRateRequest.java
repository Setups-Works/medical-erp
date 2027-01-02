package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentOrderLineRate")
public record IndentOrderRateRequest(UUID itemId, String rate) {
}
