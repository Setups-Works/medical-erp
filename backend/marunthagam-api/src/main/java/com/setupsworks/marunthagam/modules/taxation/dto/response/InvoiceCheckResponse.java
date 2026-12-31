package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "InvoiceCheck")
public record InvoiceCheckResponse(UUID id, String docNo, LocalDate docDate, String supplierInvoiceNo,
        LocalDate supplierInvoiceDate, String status, String branchName, UUID supplierId, String supplierName,
        String supplierGstin, String supplyType, int lineCount, String taxableTotal, String taxTotal,
        String grandTotal, long errorCount, long warningCount, List<InvoiceIssueResponse> issues) {
}
