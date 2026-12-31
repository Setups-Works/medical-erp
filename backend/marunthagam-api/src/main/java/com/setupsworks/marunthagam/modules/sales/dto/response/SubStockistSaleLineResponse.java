package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SubStockistSaleLine")
public record SubStockistSaleLineResponse(UUID itemId, String itemName, String batchNo, String qty, String freeQty, String rate, String amount) {
}
