package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockReservationPage")
public record StockReservationPageResponse(List<StockReservationResponse> items, long activeCount, int page, int size, long totalItems, int totalPages) {
}
