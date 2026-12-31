package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RestrictedAlertSchedule")
public record RestrictedAlertScheduleResponse(String code, String label, String status) {
}
