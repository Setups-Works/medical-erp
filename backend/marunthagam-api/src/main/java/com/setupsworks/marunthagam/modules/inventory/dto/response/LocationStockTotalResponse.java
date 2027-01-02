package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code warehouseId} null = stock not assigned to a warehouse. */
@Schema(name = "LocationTotal")
public record LocationStockTotalResponse(UUID warehouseId, String warehouseCode, String warehouseName, String qty,
        long batches) {
}
