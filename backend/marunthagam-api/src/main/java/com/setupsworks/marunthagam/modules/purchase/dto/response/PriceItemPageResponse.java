package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PurchasePriceItemPage")
public record PriceItemPageResponse(List<PriceItemSummaryResponse> items, int page, int size, long totalItems,
        int totalPages) {
}
