package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.ExpiryState;

import io.swagger.v3.oas.annotations.media.Schema;

/** A batch for the adjustment form's picker; {@code expiryState} is as in {@link StockBatchResponse}. */
@Schema(name = "PickableBatch")
public record PickableBatchResponse(UUID batchId, UUID itemId, String itemCode, String itemName, String batchNo,
        UUID branchId, String branchName, LocalDate expiryDate, long daysToExpiry, ExpiryState expiryState,
        String mrp, String qty, String status) {
}
