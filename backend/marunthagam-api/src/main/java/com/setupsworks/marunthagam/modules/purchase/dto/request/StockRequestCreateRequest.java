package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "NewStockRequest")
public record StockRequestCreateRequest(UUID id, UUID branchId, UUID customerId, UUID itemId, String qty, String note) {
}
