package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RestrictedAlertSummary")
public record RestrictedAlertSummaryResponse(long restrictedMedicines, long withBannedMatch, long withUnconfirmedRules) {
}
