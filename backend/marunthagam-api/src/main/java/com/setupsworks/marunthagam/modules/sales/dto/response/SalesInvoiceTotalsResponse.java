package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesInvoiceTotals")
public record SalesInvoiceTotalsResponse(long invoiceCount, String netTotal, long cancelledCount) {
}
