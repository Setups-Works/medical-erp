package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ShipmentSummary")
public record ShipmentSummaryResponse(long packed, long inTransit, long late, long deliveredThisWeek, int lateAfterDays) {
}
