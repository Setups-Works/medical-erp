package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "QuotationConvertRequest")
public record QuotationConvertRequest(List<QuotationPaymentRequest> payments,
        @Schema(description = "Keys of the safety warnings confirmed for this bill (CMP-13)") List<String> safetyConfirmed) {
}
