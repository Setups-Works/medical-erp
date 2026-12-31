package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope plus the summary of the whole filtered set and what the person can do. */
@Schema(name = "SalesReturnPage")
public record SalesReturnPageResponse(List<SalesReturnSummaryResponse> items, int page, int size, long totalItems, int totalPages,
        SalesReturnTotalsResponse summary, List<SalesReturnActionResponse> actions) {
}
