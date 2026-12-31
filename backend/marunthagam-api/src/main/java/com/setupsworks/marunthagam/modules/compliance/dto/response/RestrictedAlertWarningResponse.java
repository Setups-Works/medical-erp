package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RestrictedAlertWarning")
public record RestrictedAlertWarningResponse(String key, String status, Integer years, String text) {
}
