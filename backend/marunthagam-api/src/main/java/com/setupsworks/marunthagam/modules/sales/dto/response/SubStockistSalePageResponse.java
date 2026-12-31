package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SubStockistSalePage")
public record SubStockistSalePageResponse(List<SubStockistSaleResponse> items, int page, int size, long totalItems, int totalPages) {
}
