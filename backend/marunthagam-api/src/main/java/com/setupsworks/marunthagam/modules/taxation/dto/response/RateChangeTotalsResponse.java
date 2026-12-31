package com.setupsworks.marunthagam.modules.taxation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RateChangeTotals")
public record RateChangeTotalsResponse(long medicineCount, long batchCount, String stockQty, String stockValue,
        long openOrderCount) {
}
