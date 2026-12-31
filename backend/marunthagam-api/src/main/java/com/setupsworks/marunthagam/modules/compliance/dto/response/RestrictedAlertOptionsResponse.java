package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RestrictedAlertOptions")
public record RestrictedAlertOptionsResponse(List<RestrictedAlertScheduleResponse> schedules, RestrictedAlertLimitsResponse limits,
        String mode) {
}
