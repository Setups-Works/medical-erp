package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DestructionOption")
public record DestructionOptionResponse(String code, String label) {
}
