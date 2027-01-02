package com.setupsworks.marunthagam.modules.inventory.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockJournalReverseRequest")
public record StockJournalReverseRequest(String reason) {
}
