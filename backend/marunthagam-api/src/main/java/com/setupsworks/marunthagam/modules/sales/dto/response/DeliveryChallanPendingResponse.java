package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DeliveryChallanPending")
public record DeliveryChallanPendingResponse(UUID orderId, String orderNo, String customerName, String orderStatus, UUID branchId,
        List<DeliveryChallanPendingLineResponse> lines) {
}
