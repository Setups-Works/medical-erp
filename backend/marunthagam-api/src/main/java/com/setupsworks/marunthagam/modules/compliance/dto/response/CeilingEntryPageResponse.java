package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope plus the counts over all entries. */
@Schema(name = "CeilingEntryPage")
public record CeilingEntryPageResponse(List<CeilingEntryResponse> items, int page, int size, long totalItems, int totalPages, CeilingSummaryResponse summary) {
}
