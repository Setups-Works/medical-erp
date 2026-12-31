package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "QuotationSummary")
public record QuotationSummaryResponse(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, LocalDate validUntil, String customerName, String status, int lineCount, String grandTotal,
        String convertedDocNo, long version) {
}
