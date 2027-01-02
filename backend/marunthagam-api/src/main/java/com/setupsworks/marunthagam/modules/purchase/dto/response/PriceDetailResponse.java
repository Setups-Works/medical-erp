package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PurchasePriceDetail")
public record PriceDetailResponse(UUID itemId, String itemCode, String itemName, String lowestRate,
        String highestRate, String latestRate, long supplierCount, long purchaseCount,
        List<PriceHistoryResponse> items, int page, int size, long totalItems, int totalPages) {
}
