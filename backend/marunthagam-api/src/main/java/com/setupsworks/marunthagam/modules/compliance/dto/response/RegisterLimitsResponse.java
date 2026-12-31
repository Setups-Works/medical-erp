package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RegisterLimits")
public record RegisterLimitsResponse(int searchMinChars, int maxRangeDays, int defaultPageSize, int maxPageSize,
        int exportMaxRows) {
}
