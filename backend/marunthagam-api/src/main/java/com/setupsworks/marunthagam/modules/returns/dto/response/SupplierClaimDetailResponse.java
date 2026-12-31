package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SupplierClaimDetail")
public record SupplierClaimDetailResponse(UUID id, UUID branchId, String branchName, UUID fyId, String docNo,
        LocalDate docDate, SupplierClaimSupplierResponse supplier, String claimType, String claimTypeLabel, String notes,
        String status, String claimedTotal, Instant submittedAt, String creditNoteNo, LocalDate creditNoteDate,
        String creditAmount, Instant settledAt, Instant closedAt, String closeReason, Instant createdAt,
        long version, List<SupplierClaimLineResponse> lines) {
}
