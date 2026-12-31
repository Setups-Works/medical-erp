package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CashShiftSummary")
public record CashShiftSummaryResponse(UUID id, UUID branchId, String branchName, String status, Instant openedAt, Instant closedAt, String openingFloat, String expectedCash, String countedCash, String variance,
        long version) {
}
