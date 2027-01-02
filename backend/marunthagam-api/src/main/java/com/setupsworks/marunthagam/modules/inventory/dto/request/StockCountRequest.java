package com.setupsworks.marunthagam.modules.inventory.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockCountNew")
public record StockCountRequest(UUID branchId, String scope, List<UUID> itemIds, String notes) {
}
