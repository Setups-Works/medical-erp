package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesPrintTradeCharge")
public record SalesPrintTradeChargeResponse(String kind, String label, String amount) {
}
