package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PickLine")
public record PickLineResponse(UUID orderLineId, int lineNo, UUID itemId, String itemCode, String itemName, String ordered, String invoiced, String pendingQty, String pendingFree, String pending,
        List<PickAllocationResponse> allocations, String shortfall, String rack) {
}
