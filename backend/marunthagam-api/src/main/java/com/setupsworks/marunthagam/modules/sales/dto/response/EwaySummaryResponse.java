package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "EwaySummary")
public record EwaySummaryResponse(long toPrepare, long prepared, long generated, long cancelled, String threshold) {
}
