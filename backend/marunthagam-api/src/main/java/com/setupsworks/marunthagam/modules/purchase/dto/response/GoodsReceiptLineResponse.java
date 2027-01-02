package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GoodsReceiptLine")
public record GoodsReceiptLineResponse(int lineNo, UUID itemId, String itemCode, String itemName, String batchNo,
        LocalDate mfgDate, LocalDate expiryDate, boolean expired, String mrp, String receivedQty, String freeQty,
        String shortQty, String excessQty, String damagedQty, String notes) {
}
