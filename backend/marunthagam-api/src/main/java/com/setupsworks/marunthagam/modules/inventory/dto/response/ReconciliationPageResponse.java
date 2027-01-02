package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope plus the summary. */
@Schema(name = "ReconciliationPage")
public record ReconciliationPageResponse(ReconciliationSummaryResponse summary, List<ReconciliationLineResponse> items, int page, int size,
        long totalItems, int totalPages) {
}
