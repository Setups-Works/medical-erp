package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** Over the whole filtered set of batches, not just the page. */
@Schema(name = "BatchStockTotals")
public record BatchStockTotalsResponse(String totalValue, String totalQty, long batchCount) {
}
