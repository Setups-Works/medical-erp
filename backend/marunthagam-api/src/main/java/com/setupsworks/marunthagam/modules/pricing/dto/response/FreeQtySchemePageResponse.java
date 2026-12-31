package com.setupsworks.marunthagam.modules.pricing.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "FreeQtySchemePage")
public record FreeQtySchemePageResponse(List<FreeQtySchemeResponse> items, int page, int size, long totalItems,
        int totalPages) {
}
