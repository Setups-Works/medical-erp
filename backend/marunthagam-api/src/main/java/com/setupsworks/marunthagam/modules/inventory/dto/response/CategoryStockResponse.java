package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CategoryStock")
public record CategoryStockResponse(UUID categoryId, String code, String name, boolean active, long batchCount, String qty,
        String value, long missingCostBatches) {
}
