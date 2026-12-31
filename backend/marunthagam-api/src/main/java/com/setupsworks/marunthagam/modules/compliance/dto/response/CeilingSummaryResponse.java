package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CeilingSummary")
public record CeilingSummaryResponse(long activeCount, long upcomingCount, long endedCount) {
}
