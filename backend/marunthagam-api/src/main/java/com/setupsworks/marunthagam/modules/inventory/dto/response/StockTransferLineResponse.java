package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockTransferLine")
public record StockTransferLineResponse(int lineNo, UUID itemId, String itemName, String hsn, String batchNo, LocalDate expiry, String mrp,
        String qty, String value) {
}
