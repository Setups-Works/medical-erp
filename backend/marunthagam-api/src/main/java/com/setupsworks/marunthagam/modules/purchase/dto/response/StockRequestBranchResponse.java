package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockRequestBranch")
public record StockRequestBranchResponse(UUID id, String name) {
}
