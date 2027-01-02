package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope plus the summary. */
@Schema(name = "LowStockPage")
public record LowStockPageResponse(List<LowStockLineResponse> items, int page, int size, long totalItems, int totalPages,
        LowStockSummaryResponse summary) {
}
