package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RestrictedAlertRow")
public record RestrictedAlertRowResponse(UUID itemId, String name, String genericName, String dosageForm, String packLabel,
        String scheduleCode, String scheduleLabel, boolean restricted, Boolean rxRequired,
        List<RestrictedAlertWarningResponse> warnings, RestrictedAlertBannedResponse banned, RestrictedAlertCeilingResponse ceiling,
        String source) {
}
