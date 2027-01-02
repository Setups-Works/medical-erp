package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockStatementSent")
public record StockStatementSentResponse(String month, String companyName, long items) {
}
