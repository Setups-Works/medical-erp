package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "QuotationLine")
public record QuotationLineResponse(int lineNo, UUID itemId, String itemName, String packLabel, String hsnCode, String qty, String looseQty, String mrp, String rate, String discountPct, String gstRate,
        String taxable, String tax, String total) {
}
