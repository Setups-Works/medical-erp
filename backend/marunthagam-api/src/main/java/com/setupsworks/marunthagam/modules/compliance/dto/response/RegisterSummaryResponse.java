package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RegisterSummary")
public record RegisterSummaryResponse(long entries, long lines) {
}
