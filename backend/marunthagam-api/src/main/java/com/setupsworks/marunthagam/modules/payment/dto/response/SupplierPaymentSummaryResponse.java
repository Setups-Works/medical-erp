package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.SettlementStatus;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SupplierPaymentSummaryRow")
public record SupplierPaymentSummaryResponse(UUID id, String docNo, UUID branchId, String branchName, UUID supplierId,
        String supplierName, LocalDate paymentDate, String amount, String allocated, String onAccount,
        String modeCode, String modeLabel, String reference, String chequeNo, LocalDate chequeDate,
        String chequeBank, boolean pdc, boolean pendingClearance, SettlementStatus status, Instant clearedAt,
        Instant reversedAt, String reversalReason, Instant createdAt, long version) {
}
