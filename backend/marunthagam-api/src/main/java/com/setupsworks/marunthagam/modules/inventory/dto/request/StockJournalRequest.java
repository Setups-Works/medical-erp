package com.setupsworks.marunthagam.modules.inventory.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockJournalNew")
public record StockJournalRequest(UUID branchId, String notes, List<StockJournalTakeRequest> takes, List<StockJournalMakeRequest> makes) {
}
