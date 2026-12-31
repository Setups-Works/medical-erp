package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PosTotals")
public record PosTotalsResponse(String subTotal, String itemDiscount, String billDiscount, String taxable, String cgst,
        String sgst, String igst, String cess, String roundOff, String grandTotal, String services, String offerDiscount) {
}
