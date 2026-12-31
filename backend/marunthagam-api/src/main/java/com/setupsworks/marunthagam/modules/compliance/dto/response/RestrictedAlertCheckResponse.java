package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RestrictedAlertCheck")
public record RestrictedAlertCheckResponse(UUID itemId, String mode, RestrictedAlertRowResponse alert) {
}
