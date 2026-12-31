package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesInvoiceDetailLine")
public record SalesInvoiceLineResponse(UUID id, int lineNo, UUID itemId, String itemName, String batchNo, LocalDate expiryDate,
        String qty, String freeQty, String mrp, String rate, String discountPct, String discount, String gstRate,
        String taxable, String cgst, String sgst, String igst, String lineTotal, String hsnCode) {
}
