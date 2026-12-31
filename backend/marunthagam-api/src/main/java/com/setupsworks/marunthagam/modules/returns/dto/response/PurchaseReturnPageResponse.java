package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope. */
@Schema(name = "ReturnPage")
public record PurchaseReturnPageResponse(List<PurchaseReturnSummaryResponse> items, int page, int size, long totalItems, int totalPages) {
}
