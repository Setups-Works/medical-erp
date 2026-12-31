package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope plus the counts. */
@Schema(name = "BannedDrugPage")
public record BannedDrugPageResponse(List<BannedDrugResponse> items, int page, int size, long totalItems, int totalPages, BannedDrugSummaryResponse summary) {
}
