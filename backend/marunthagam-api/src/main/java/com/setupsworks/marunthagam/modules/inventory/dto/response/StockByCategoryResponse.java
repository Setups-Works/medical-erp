package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockByCategory")
public record StockByCategoryResponse(List<CategoryStockResponse> items, String totalQty, String totalValue, long totalBatches) {
}
