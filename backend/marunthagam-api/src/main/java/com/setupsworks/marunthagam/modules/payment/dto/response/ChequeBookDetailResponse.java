package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChequeBookDetail")
public record ChequeBookDetailResponse(ChequeBookResponse book, ChequeFormatResponse format,
        List<ChequeLeafResponse> leaves) {
}
