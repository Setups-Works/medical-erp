package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.LowStockState;

import io.swagger.v3.oas.annotations.media.Schema;

/** Quantities are 4-decimal strings; {@code maxQty}, {@code reorderQty} and {@code suggestedOrderQty} may be null. */
@Schema(name = "LowStockLine")
public record LowStockLineResponse(UUID itemId, String itemCode, String itemName, UUID branchId, String branchName,
        String onHandQty, String minQty, String maxQty, String reorderQty, String suggestedOrderQty,
        LowStockState state) {
}
