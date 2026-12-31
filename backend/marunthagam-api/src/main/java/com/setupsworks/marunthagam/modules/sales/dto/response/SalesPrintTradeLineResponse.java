package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesPrintTradeLine")
public record SalesPrintTradeLineResponse(int lineNo, String pack, String maker, String makerName, String amount) {
}
