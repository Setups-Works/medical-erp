package com.setupsworks.marunthagam.modules.sales.dto.response;


import io.swagger.v3.oas.annotations.media.Schema;

/** The GST at one rate, for the GST table under the totals. */
@Schema(name = "SalesInvoiceQuoteTax")
public record SalesInvoiceQuoteTaxResponse(String gstRate, String taxable, String cgst, String sgst, String igst) {
}
