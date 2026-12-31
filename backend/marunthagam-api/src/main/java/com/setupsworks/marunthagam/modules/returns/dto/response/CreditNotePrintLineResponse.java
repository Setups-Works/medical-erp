package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code itemName}, {@code qty} and {@code rate} are null on a rate-difference note (one line per GST rate). */
@Schema(name = "CreditNotePrintLine")
public record CreditNotePrintLineResponse(int lineNo, String itemName, String batchNo, String qty, String rate, String gstRate,
        String taxable, String cgst, String sgst, String igst, String total) {
}
