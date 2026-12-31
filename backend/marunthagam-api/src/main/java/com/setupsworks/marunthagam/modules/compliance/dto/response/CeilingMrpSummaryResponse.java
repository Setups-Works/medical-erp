package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CeilingMrpSummary")
public record CeilingMrpSummaryResponse(long overCount, long withinCount, long noRateCount) {
}
