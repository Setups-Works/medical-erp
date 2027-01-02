package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReasonView")
public record StockAdjustmentReasonResponse(String code, String label, String direction, int sortOrder) {
}
