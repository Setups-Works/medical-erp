package com.setupsworks.marunthagam.modules.inventory.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockJournalMake")
public record StockJournalMakeRequest(UUID itemId, String batchNo, LocalDate expiry, String mrp, String qty) {
}
