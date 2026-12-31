package com.setupsworks.marunthagam.modules.taxation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * One row. Money and quantity are decimal strings at 4 dp, {@code rate} text at 2 dp or more. {@code hsn} is null and
 * {@code missing} true for the row of lines whose medicine has no HSN. {@code unitCode} / {@code unitLabel} are null
 * when the medicine has no unit. {@code cess} is always 0 (a sales line has no cess column).
 */
@Schema(name = "HsnSummaryRow")
public record HsnSummaryRowResponse(String hsn, boolean missing, String description, int itemCount, String unitCode,
        String unitLabel, String rate, long lineCount, String totalQty, String totalValue, String taxable,
        String cgst, String sgst, String igst, String cess) {
}
