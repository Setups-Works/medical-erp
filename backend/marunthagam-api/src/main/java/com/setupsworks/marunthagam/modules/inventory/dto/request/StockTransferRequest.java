package com.setupsworks.marunthagam.modules.inventory.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockTransferNew")
public record StockTransferRequest(UUID fromBranchId, UUID toBranchId, String notes, List<StockTransferLineRequest> lines) {
}
