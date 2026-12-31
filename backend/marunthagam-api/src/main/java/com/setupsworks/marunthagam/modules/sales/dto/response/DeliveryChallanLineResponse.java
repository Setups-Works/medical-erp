package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DeliveryChallanLine")
public record DeliveryChallanLineResponse(int lineNo, UUID orderLineId, UUID itemId, String itemCode, String itemName, String qty,
        String freeQty) {
}
