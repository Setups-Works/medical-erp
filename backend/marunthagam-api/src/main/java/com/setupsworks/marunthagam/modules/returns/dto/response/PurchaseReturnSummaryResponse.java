package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReturnSummary")
public record PurchaseReturnSummaryResponse(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
        UUID supplierId, String supplierName, String invoiceDocNo, String reason, String reasonLabel,
        String status, int lineCount, String grandTotal, long version) {
}
