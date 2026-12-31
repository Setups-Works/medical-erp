package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CustomerClaimDetail")
public record CustomerClaimDetailResponse(UUID id, UUID branchId, String branchName, UUID fyId, String docNo,
        LocalDate docDate, CustomerClaimCustomerResponse customer, String claimType, String claimTypeLabel,
        String invoiceRef, LocalDate invoiceDate, String notes, String status, String claimedTotal,
        String creditNoteNo, LocalDate creditNoteDate, String creditAmount, Instant resolvedAt, Instant closedAt, String closeReason,
        Instant createdAt, long version, List<CustomerClaimLineResponse> lines) {
}
