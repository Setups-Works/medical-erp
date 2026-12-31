package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesInvoiceSummary")
public record SalesInvoiceSummaryResponse(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName,
        String customerName, String customerGstin, UUID partyId, String status, String saleType, long lineCount,
        String gross, String discount, String taxable, String tax, String roundOff, String net, Instant postedAt,
        String paymentMode, boolean onCredit, LocalDate dueDate, boolean interState) {
}
