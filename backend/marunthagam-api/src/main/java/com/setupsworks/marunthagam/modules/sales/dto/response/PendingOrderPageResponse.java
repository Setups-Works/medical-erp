package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PendingOrderPage")
public record PendingOrderPageResponse(List<PendingOrderResponse> items, long backorderLines, int page, int size, long totalItems, int totalPages) {
}
