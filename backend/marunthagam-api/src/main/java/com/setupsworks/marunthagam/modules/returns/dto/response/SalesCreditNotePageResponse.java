package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope plus the summary of the whole filtered set and what can be done where. */
@Schema(name = "SalesCreditNotePage")
public record SalesCreditNotePageResponse(List<SalesCreditNoteSummaryResponse> items, int page, int size, long totalItems, int totalPages,
        SalesCreditNoteTotalsResponse summary, List<SalesCreditNoteActionResponse> actions) {
}
