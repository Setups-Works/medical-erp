package com.setupsworks.marunthagam.modules.payment.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChequeFormatRequest")
public record ChequeFormatRequest(String name, String widthMm, String heightMm, String dateX, String dateY, String payeeX,
        String payeeY, String wordsX, String wordsY, String amountX, String amountY, String crossingX,
        String crossingY, String dateFormat, Boolean active) {
}
