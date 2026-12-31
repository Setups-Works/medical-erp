package com.setupsworks.marunthagam.modules.pricing.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "TradeSchemePage")
public record TradeSchemePageResponse(List<TradeSchemeResponse> items, int page, int size, long totalItems,
        int totalPages) {
}
