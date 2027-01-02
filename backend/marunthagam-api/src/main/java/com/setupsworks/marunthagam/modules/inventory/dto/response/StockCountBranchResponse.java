package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockCountBranch")
public record StockCountBranchResponse(UUID id, String name, String code) {
}
