package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "LocationMoveView")
public record LocationMoveResponse(UUID id, UUID branchId, UUID batchId, String batchNo, UUID fromWarehouseId,
        UUID toWarehouseId, String qty, String note, Instant createdAt) {
}
