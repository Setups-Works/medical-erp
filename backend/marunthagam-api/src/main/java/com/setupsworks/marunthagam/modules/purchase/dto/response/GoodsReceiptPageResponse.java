package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope. */
@Schema(name = "GoodsReceiptPage")
public record GoodsReceiptPageResponse(List<GoodsReceiptSummaryResponse> items, int page, int size, long totalItems,
        int totalPages) {
}
