package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope plus the totals. */
@Schema(name = "StockPage")
public record StockPageResponse(List<StockLineResponse> items, int page, int size, long totalItems, int totalPages,
        StockTotalsResponse totals) {
}
