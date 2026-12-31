package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesOrderLine")
public record SalesOrderLineResponse(int lineNo, UUID itemId, String itemCode, String itemName, String qty, String freeQty,
        String rate, String discountPct, String amount) {
}
