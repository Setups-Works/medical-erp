package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.ExpiryState;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "BatchDetail")
public record BatchDetailResponse(UUID id, UUID itemId, String itemCode, String itemName, UUID branchId, String branchName,
        String batchNo, LocalDate mfgDate, LocalDate expiryDate, String mrp, String ptr, String purchaseRate,
        String landedCost, String qty, String value, String status, String blockReason, long daysToExpiry,
        ExpiryState expiryState, UUID categoryId, String categoryCode, String categoryName, long version, List<SameBatchResponse> elsewhere) {
}
