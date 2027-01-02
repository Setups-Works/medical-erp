package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockCountOptions")
public record StockCountOptionsResponse(List<StockCountBranchResponse> branches, int maxLines, int maxItems, boolean canManage, boolean canPost) {
}
