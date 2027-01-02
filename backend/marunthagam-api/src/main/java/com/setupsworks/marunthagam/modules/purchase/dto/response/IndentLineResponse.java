package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentLine")
public record IndentLineResponse(UUID id, int lineNo, UUID itemId, String itemName, String itemCode, String qty, String fulfilment,
        String qtyFulfilled, IndentDocRefResponse purchaseOrder, IndentDocRefResponse stockTransfer, String declinedReason) {
}
