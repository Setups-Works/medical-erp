package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockJournalOptions")
public record StockJournalOptionsResponse(List<StockJournalBranchResponse> branches, int maxLines, boolean canManage) {
}
