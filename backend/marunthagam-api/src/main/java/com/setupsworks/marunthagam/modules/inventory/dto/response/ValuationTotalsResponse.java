package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** Over the whole filtered set, not just the page. */
@Schema(name = "ValuationTotals")
public record ValuationTotalsResponse(String qty, String value, long batchCount, long missingCostBatches) {
}
