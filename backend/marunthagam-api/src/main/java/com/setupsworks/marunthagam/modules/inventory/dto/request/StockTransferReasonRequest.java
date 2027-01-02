package com.setupsworks.marunthagam.modules.inventory.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockTransferReasonRequest")
public record StockTransferReasonRequest(String reason) {
}
