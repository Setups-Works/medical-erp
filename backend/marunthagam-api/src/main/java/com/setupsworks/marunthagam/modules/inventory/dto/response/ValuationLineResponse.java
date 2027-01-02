package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code qty} and {@code value} are 4-decimal strings; {@code missingCostBatches} batches have no known cost. */
@Schema(name = "ValuationLine")
public record ValuationLineResponse(String key, String label, String qty, String value, long batchCount,
        long missingCostBatches) {
}
