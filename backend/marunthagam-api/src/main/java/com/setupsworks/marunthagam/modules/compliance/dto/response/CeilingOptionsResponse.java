package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CeilingOptions")
public record CeilingOptionsResponse(String mode, CeilingLimitsResponse limits) {
}
