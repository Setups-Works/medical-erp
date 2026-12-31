package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "QuotationConverted")
public record QuotationConvertedResponse(QuotationDetailResponse quotation, UUID invoiceId, String invoiceNo, String grandTotal, boolean priceChanged) {
}
