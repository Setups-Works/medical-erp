package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChequeFormat")
public record ChequeFormatResponse(UUID id, String name, String widthMm, String heightMm, String dateX, String dateY, String payeeX,
        String payeeY, String wordsX, String wordsY, String amountX, String amountY, String crossingX,
        String crossingY, String dateFormat, boolean active, long version) {
}
