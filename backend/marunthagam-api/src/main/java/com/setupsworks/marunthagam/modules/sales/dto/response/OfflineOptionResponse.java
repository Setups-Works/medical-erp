package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OfflineOption")
public record OfflineOptionResponse(String code, String label) {
}
