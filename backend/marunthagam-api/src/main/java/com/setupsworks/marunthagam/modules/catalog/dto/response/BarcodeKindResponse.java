package com.setupsworks.marunthagam.modules.catalog.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "KindOption")
public record BarcodeKindResponse(String code, String label) {
}
