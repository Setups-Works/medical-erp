package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockMovement")
public record StockItemMovementResponse(UUID id, Instant occurredAt, String movementType, String qtyChange, UUID batchId,
        String batchNo, UUID branchId, String sourceType, UUID sourceId) {
}
