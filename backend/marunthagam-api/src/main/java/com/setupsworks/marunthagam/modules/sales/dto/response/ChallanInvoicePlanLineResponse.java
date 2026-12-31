package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChallanInvoicePlanLine")
public record ChallanInvoicePlanLineResponse(UUID orderLineId, UUID itemId, String itemCode, String itemName, String qty, String freeQty,
        List<ChallanInvoiceBatchResponse> batches, String shortfall, String overOrder) {
}
