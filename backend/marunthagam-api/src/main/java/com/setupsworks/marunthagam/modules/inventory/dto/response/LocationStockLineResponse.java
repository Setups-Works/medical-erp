package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "LocationLine")
public record LocationStockLineResponse(UUID batchId, String batchNo, java.time.LocalDate expiryDate, UUID itemId,
        String itemCode, String itemName, UUID branchId, String branchName, UUID warehouseId, String warehouseCode,
        String warehouseName, boolean coldRoom, String qty) {
}
