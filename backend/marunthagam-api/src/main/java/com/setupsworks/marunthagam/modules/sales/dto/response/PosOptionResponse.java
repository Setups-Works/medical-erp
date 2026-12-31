package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PosOption")
public record PosOptionResponse(String code, String label) {
}
