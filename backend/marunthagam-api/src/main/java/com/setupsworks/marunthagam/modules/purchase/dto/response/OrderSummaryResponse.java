package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OrderSummary")
public record OrderSummaryResponse(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
        UUID supplierId, String supplierName, LocalDate expectedDate, String status, int lineCount,
        String subtotal, long version) {
}
