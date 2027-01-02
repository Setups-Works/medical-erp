package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PurchasePriceItemSummary")
public record PriceItemSummaryResponse(UUID itemId, String itemCode, String itemName, String lowestRate,
        String highestRate, String latestRate, UUID latestSupplierId, String latestSupplierName, LocalDate latestDate,
        long supplierCount, long purchaseCount, String previousRate, String changePct) {
}
