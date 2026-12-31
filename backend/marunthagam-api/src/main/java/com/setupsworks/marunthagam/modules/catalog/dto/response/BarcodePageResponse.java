package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope. */
@Schema(name = "BarcodePage")
public record BarcodePageResponse(List<BarcodeResponse> items, int page, int size, long totalItems, int totalPages) {
}
