package com.setupsworks.marunthagam.modules.pricing.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PriceRate")
public record PriceRateResponse(UUID itemId, String itemCode, String itemName, String rate) {
}
