package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code tax} = CGST + SGST + IGST + cess; {@code net} = grand total after round-off (same as the list). */
@Schema(name = "SalesInvoiceDetailTotals")
public record SalesInvoiceDetailTotalsResponse(String gross, String discount, String taxable, String cgst, String sgst, String igst,
        String cess, String tax, String roundOff, String net) {
}
