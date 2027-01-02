package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "HistoryRow")
public record PriceHistoryResponse(UUID supplierId, String supplierName, UUID invoiceId, String docNo,
        String supplierInvoiceNo, LocalDate invoiceDate, String rate, String qty, String previousRate,
        String changePct) {
}
