package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ExpiryBatch")
public record ExpiryBatchResponse(UUID batchId, UUID itemId, String itemCode, String itemName, String batchNo,
        UUID branchId, String branchName, LocalDate expiryDate, long daysToExpiry, String qty, String mrp,
        String landedCost, String value, String status) {
}
