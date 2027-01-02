package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockTransferOptions")
public record StockTransferOptionsResponse(List<StockTransferBranchResponse> fromBranches, List<StockTransferBranchResponse> toBranches, int maxLines, boolean canManage) {
}
