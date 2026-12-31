package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DestructionSummary")
public record DestructionSummaryResponse(UUID id, String docNo, UUID branchId, String branchName, LocalDate destroyedOn, UUID adjustmentId, String adjustmentNo, String reasonCode, String methodCode, String status, int lineCount,
        String totalQty, long version) {
}
