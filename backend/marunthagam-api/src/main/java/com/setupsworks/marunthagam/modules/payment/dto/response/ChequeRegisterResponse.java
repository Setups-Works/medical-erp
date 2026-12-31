package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChequeRegister")
public record ChequeRegisterResponse(List<ChequeLeafResponse> items, long issued, long cleared, long cancelled,
        String outstandingAmount, int page, int size, long totalItems, int totalPages) {
}
