package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockDestruction")
public record StockDestructionResponse(UUID id, String docNo, UUID branchId, String branchName, LocalDate destroyedOn, UUID adjustmentId, String adjustmentNo, String reasonCode, String reasonLabel, String methodCode, String methodLabel,
        String location, String agency, String notes, String status, String cancelReason, java.time.Instant cancelledAt, java.time.Instant createdAt, String totalQty, long version, List<DestructionLineResponse> lines, List<DestructionWitnessResponse> witnesses) {
}
