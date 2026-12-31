package com.setupsworks.marunthagam.modules.taxation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "HsnSummaryTotals")
public record HsnSummaryTotalsResponse(String totalValue, String taxable, String cgst, String sgst, String igst, String cess,
        String totalTax, long invoiceCount, long lineCount, long missingHsnLines) {
}
