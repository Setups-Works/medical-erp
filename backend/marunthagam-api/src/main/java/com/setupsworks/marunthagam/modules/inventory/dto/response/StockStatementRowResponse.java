package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockStatementRow")
public record StockStatementRowResponse(UUID itemId, String itemCode, String itemName, UUID manufacturerId, String manufacturerName,
        String opening, String purchase, String purchaseReturn, String sales, String salesReturn, String free,
        String other, String closing) {
}
