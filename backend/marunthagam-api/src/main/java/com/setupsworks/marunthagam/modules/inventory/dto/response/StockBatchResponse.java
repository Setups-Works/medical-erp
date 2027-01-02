package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.ExpiryState;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockBatch")
public record StockBatchResponse(UUID id, UUID branchId, String branchName, String batchNo, LocalDate mfgDate,
        LocalDate expiryDate, String mrp, String ptr, String purchaseRate, String landedCost, String qty,
        String value, String status, long daysToExpiry, ExpiryState expiryState) {
}
