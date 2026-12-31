package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the government's invoice portal returned (WHS-06). Null until the invoice has an IRN. */
@Schema(name = "SalesPrintEInvoice")
public record SalesPrintEInvoiceResponse(String irn, String ackNo, Instant ackAt, String signedQr) {
}
