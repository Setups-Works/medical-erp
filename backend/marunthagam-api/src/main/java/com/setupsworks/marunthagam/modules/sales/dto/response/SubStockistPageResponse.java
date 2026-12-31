package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SubStockistPage")
public record SubStockistPageResponse(List<SubStockistResponse> items, int page, int size, long totalItems, int totalPages) {
}
