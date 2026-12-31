package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the invoice would come to if it were posted now. {@code buyer} is null for a walk-in. Money is decimal text with 2 decimals. */
@Schema(name = "SalesInvoiceQuote")
public record SalesInvoiceQuoteResponse(LocalDate docDate, boolean interState, boolean billOfSupply, String sellerLicence, SalesInvoiceQuoteBuyerResponse buyer,
        List<SalesInvoiceQuoteLineResponse> lines, List<SalesInvoiceQuoteTaxResponse> taxes, String gross, String discount, String taxable, String cgst, String sgst,
        String igst, String charges, String chargesGst, String roundOff, String net) {
}
