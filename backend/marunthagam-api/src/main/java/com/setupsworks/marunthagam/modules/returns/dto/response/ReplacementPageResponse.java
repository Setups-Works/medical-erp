package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReplacementPage")
public record ReplacementPageResponse(List<ReplacementRowResponse> items, ReplacementSummaryResponse summary, int page, int size, long totalItems, int totalPages) {
}
