package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RestrictedAlertLimits")
public record RestrictedAlertLimitsResponse(int minSearchLength, int defaultPageSize, int maxPageSize) {
}
