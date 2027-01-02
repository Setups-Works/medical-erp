package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope plus the configured windows, the tab summary and the actions. */
@Schema(name = "ExpiryPage")
public record ExpiryPageResponse(String window, List<Integer> windows, List<ExpiryBatchResponse> items, int page, int size,
        long totalItems, int totalPages, List<ExpirySummaryResponse> summary, List<ExpiryActionResponse> actions) {
}
