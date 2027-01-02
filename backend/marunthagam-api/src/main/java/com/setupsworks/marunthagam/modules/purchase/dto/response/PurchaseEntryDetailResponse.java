package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PurchaseEntryDetail")
public record PurchaseEntryDetailResponse(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
        UUID supplierId, String supplierName, String supplierInvoiceNo, LocalDate supplierInvoiceDate,
        String status, String notes, String taxable, String cgst, String sgst, String igst, String discount,
        String freight, String otherCharges, String roundOff, String grandTotal, Instant postedAt, Instant reversedAt, String reverseReason,
        long version, List<PurchaseEntryLineResponse> lines, List<RateDeviationResponse> deviations,
        List<String> possibleDuplicates, String supplierGstWarning) {
}
