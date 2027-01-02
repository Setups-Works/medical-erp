package com.setupsworks.marunthagam.modules.purchase.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockRequestCreated")
public record StockRequestCreatedResponse(StockRequestResponse request, boolean replayed) {
}
