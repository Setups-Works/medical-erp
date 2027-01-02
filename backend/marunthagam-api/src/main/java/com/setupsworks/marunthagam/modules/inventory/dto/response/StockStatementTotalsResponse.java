package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockStatementTotals")
public record StockStatementTotalsResponse(long itemCount, String opening, String purchase, String purchaseReturn, String sales,
        String salesReturn, String free, String other, String closing) {
}
