package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PodSummary")
public record PodSummaryResponse(long awaiting, long delivered) {
}
