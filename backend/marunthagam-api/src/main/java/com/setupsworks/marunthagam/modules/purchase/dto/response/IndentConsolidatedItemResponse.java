package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentConsolidatedItem")
public record IndentConsolidatedItemResponse(UUID itemId, String itemName, String itemCode, String totalQty, String onHand,
        List<IndentOutletQtyResponse> outlets) {
}
