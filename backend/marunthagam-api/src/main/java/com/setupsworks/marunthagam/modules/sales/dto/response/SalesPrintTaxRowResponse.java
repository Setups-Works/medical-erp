package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** One row of the GST summary a printed bill carries: the lines of one rate added up (exact decimals, in Java). */
@Schema(name = "SalesPrintTaxRow")
public record SalesPrintTaxRowResponse(String gstRate, String taxable, String cgst, String sgst, String igst) {
}
