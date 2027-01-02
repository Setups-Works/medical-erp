package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockJournalLine")
public record StockJournalLineResponse(String side, int lineNo, UUID itemId, String itemName, UUID batchId, String batchNo, LocalDate expiry,
        String mrp, String unitCost, String qty) {
}
