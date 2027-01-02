package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockBatches")
public record StockBatchesResponse(StockItemResponse item, List<StockBatchResponse> batches) {
}
