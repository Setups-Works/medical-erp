package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockVoucherOptions")
public record StockVoucherOptionsResponse(List<StockVoucherBranchResponse> branches, List<LookupItem> inReasons, List<LookupItem> outReasons, int maxLines, boolean canManage) {
}
