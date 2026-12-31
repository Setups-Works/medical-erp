package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** One order line and what is left of it to pack. */
@Schema(name = "DeliveryChallanPendingLine")
public record DeliveryChallanPendingLineResponse(UUID orderLineId, int lineNo, UUID itemId, String itemCode, String itemName,
        String ordered, String orderedFree, String packed, String packedFree, String left, String leftFree) {
}
