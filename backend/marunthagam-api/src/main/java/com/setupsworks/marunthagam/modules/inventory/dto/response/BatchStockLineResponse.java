package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.ExpiryState;

import io.swagger.v3.oas.annotations.media.Schema;

/** One batch on the Batch stock list (/inventory/batches, INV-01): the batch, its medicine and its branch. */
@Schema(name = "BatchStockLine")
public record BatchStockLineResponse(UUID id, UUID itemId, String itemCode, String itemName, UUID branchId,
        String branchName, String batchNo, LocalDate mfgDate, LocalDate expiryDate, String mrp, String ptr,
        String purchaseRate, String landedCost, String qty, String value, String status, long daysToExpiry,
        ExpiryState expiryState) {
}
