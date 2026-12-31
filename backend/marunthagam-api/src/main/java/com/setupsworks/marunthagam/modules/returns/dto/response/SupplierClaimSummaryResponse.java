package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SupplierClaimSummary")
public record SupplierClaimSummaryResponse(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
        UUID supplierId, String supplierName, String claimType, String claimTypeLabel, String status, int lineCount,
        String claimedTotal, String creditAmount, long version) {
}
