package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.AdjustmentStatus;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "AdjustmentView")
public record StockAdjustmentResponse(UUID id, String docNo, UUID branchId, String branchName, AdjustmentStatus status,
        String reasonCode, String reasonLabel, String note, UUID createdBy, String createdByName,
        Instant createdAt, UUID decidedBy, String decidedByName, Instant decidedAt, String decisionNote,
        long lineCount, List<StockAdjustmentLineResponse> lines, Instant updatedAt, long version) {
}
