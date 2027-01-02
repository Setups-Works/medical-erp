package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** Over the whole filtered set, not just the page. */
@Schema(name = "StockTotals")
public record StockTotalsResponse(String totalValue, String totalQty, long itemCount) {
}
