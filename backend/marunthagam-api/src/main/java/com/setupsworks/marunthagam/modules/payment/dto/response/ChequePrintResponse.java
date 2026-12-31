package com.setupsworks.marunthagam.modules.payment.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChequePrint")
public record ChequePrintResponse(ChequeLeafResponse leaf, ChequeFormatResponse format, String holderName) {
}
