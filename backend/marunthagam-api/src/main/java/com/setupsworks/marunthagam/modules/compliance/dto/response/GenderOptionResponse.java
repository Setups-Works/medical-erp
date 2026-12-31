package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GenderOption")
public record GenderOptionResponse(String code, String label) {
}
