package com.setupsworks.marunthagam.modules.purchase.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockRequestCancel")
public record StockRequestCancelRequest(String reason) {
}
