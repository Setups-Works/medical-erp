package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "HeldBillSummary")
public record HeldBillSummaryResponse(UUID id, UUID branchId, String branchName, String label, String customerName,
        UUID partyId, UUID heldById, String heldByName, Instant heldAt, int lineCount, String qtyTotal,
        String status, String notes, long version) {
}
