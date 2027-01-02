package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "LocationStockPage")
public record LocationStockPageResponse(List<LocationStockLineResponse> items, int page, int size, long totalItems, int totalPages,
        List<LocationStockTotalResponse> totals) {
}
