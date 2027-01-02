package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** Over every level matching q and branchId, whatever the view, so the tabs can show their counts. */
@Schema(name = "LowStockSummary")
public record LowStockSummaryResponse(long lowCount, long outCount, long levelsSetCount) {
}
