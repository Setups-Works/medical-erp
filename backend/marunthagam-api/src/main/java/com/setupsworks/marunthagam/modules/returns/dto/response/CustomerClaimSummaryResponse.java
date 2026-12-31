package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CustomerClaimSummary")
public record CustomerClaimSummaryResponse(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
        UUID customerId, String customerName, String claimType, String claimTypeLabel, String invoiceRef,
        String status, int lineCount, String claimedTotal, String creditAmount, long version) {
}
