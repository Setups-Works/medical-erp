package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "QuotationDetail")
public record QuotationDetailResponse(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, LocalDate validUntil, UUID partyId, String customerName, String notes, String billDiscountPct,
        String status, String subtotal, String discount, String taxable, String tax, String roundOff, String grandTotal, UUID convertedInvoiceId, String convertedDocNo, Instant convertedAt,
        String cancelReason, long version, List<QuotationLineResponse> lines) {
}
