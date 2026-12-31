package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "HeldBillDetail")
public record HeldBillDetailResponse(UUID id, UUID branchId, String branchName, String label, UUID partyId,
        String customerName, String notes, String status, Instant heldAt, UUID heldById, String heldByName,
        Instant discardedAt, UUID discardedById, String discardedByName, int lineCount, String qtyTotal,
        long version, List<HeldBillLineResponse> lines, List<HeldBillActionResponse> actions) {
}
