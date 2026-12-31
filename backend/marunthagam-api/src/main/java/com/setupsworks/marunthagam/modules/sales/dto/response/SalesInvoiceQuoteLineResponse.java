package com.setupsworks.marunthagam.modules.sales.dto.response;


import io.swagger.v3.oas.annotations.media.Schema;

/** A line as it would be billed. {@code schemeFreeQty}: what a running free-quantity scheme gives for the quantity, null without one. */
@Schema(name = "SalesInvoiceQuoteLine")
public record SalesInvoiceQuoteLineResponse(String rate, String gstRate, String taxable, String tax, String total,
        String schemeFreeQty) {
}
