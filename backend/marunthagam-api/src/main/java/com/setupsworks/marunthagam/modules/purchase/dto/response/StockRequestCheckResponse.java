package com.setupsworks.marunthagam.modules.purchase.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockRequestCheck")
public record StockRequestCheckResponse(int notified, int sent, int notSent) {
}
