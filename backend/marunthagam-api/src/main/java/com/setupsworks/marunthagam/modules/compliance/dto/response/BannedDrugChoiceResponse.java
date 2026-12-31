package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "BannedDrugChoice")
public record BannedDrugChoiceResponse(String code, String label) {
}
