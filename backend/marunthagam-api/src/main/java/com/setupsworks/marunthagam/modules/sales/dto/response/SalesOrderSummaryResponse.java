package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesOrderSummary")
public record SalesOrderSummaryResponse(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
        UUID customerId, String customerName, String source, LocalDate expectedDate, String status, int lineCount,
        String subtotal, long version) {
}
