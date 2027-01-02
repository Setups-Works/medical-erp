package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope. */
@Schema(name = "AdjustmentPage")
public record StockAdjustmentPageResponse(List<StockAdjustmentSummaryResponse> items, int page, int size, long totalItems, int totalPages) {
}
