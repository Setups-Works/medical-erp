package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OnlinePaymentPage")
public record OnlinePaymentPageResponse(List<OnlinePaymentResponse> items, int page, int size, long totalItems,
        int totalPages) {
}
