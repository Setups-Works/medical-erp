package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.AdjustmentStatus;

import io.swagger.v3.oas.annotations.media.Schema;

/** One row of the list. */
@Schema(name = "AdjustmentSummary")
public record StockAdjustmentSummaryResponse(UUID id, String docNo, UUID branchId, String branchName, AdjustmentStatus status,
        String reasonCode, String reasonLabel, String note, UUID createdBy, String createdByName,
        Instant createdAt, Instant decidedAt, long lineCount, Instant updatedAt, long version) {
}
