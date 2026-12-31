package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DetailService")
public record SalesInvoiceServiceLineResponse(int lineNo, String name, String sacCode, String qty, String rate, String gstRate,
        String taxable, String cgst, String sgst, String igst, String lineTotal) {
}
