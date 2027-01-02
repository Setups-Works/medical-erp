package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReorderLevel")
public record ReorderLevelResponse(UUID id, UUID itemId, String itemCode, String itemName, UUID branchId,
        String branchName, String minQty, String maxQty, String reorderQty, java.time.Instant updatedAt,
        long version) {
}
