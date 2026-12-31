package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReplacementDetail")
public record ReplacementDetailResponse(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, UUID customerId, String customerName, String notes, String status, long ageDays, String qtyDue,
        String qtyReplaced, String cancelReason, List<ReplacementLineResponse> lines, List<ReplacementSupplyResponse> supplies, long version) {
}
