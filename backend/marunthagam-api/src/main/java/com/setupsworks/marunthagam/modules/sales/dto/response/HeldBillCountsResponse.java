package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "HeldBillSummaryCounts")
public record HeldBillCountsResponse(long openCount, long discardedCount) {
}
