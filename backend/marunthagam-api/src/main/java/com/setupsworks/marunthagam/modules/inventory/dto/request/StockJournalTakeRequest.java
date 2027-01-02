package com.setupsworks.marunthagam.modules.inventory.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockJournalTake")
public record StockJournalTakeRequest(UUID batchId, String qty) {
}
