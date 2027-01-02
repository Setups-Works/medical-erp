package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockJournalBranch")
public record StockJournalBranchResponse(UUID id, String name, String code) {
}
