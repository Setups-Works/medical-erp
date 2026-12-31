package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChallanInvoicePlan")
public record ChallanInvoicePlanResponse(UUID orderId, String orderNo, String customerName, String branchName, List<ChallanInvoiceChoiceResponse> challans,
        List<ChallanInvoicePlanLineResponse> lines, boolean ready) {
}
