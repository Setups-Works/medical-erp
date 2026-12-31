package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReturnInspectionSummary")
public record ReturnInspectionSummaryResponse(long pending, long inspected) {
}
