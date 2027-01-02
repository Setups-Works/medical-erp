package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** Quantities are signed decimal text with 4 decimals; before / after are null until the adjustment is approved. */
@Schema(name = "LineView")
public record StockAdjustmentLineResponse(UUID id, int lineNo, UUID batchId, UUID itemId, String itemCode, String itemName,
        String batchNo, LocalDate expiryDate, String mrp, String qtyChange, String qtyBefore, String qtyAfter) {
}
