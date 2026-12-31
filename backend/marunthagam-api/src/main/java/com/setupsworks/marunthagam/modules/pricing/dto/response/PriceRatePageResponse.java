package com.setupsworks.marunthagam.modules.pricing.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PriceRatePage")
public record PriceRatePageResponse(List<PriceRateResponse> items, int page, int size, long totalItems,
        int totalPages) {
}
