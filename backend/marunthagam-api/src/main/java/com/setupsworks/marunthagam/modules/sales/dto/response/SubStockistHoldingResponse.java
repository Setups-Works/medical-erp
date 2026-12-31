package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SubStockistHolding")
public record SubStockistHoldingResponse(UUID itemId, String itemCode, String itemName, String supplied, String returned, String sold, String held) {
}
