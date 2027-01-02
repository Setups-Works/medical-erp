package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PurchaseInvoiceSummary")
public record PurchaseInvoiceSummaryResponse(UUID id, UUID branchId, String branchName, String docNo,
        LocalDate docDate, UUID supplierId, String supplierName, String supplierInvoiceNo,
        LocalDate supplierInvoiceDate, String status, String taxableTotal, String taxTotal, String discountTotal,
        String grandTotal, long version) {
}
