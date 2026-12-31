package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "EwayOption")
public record EwayOptionResponse(String code, String label) {
}
