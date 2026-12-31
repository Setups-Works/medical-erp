package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PosLastLine")
public record PosLastLineResponse(UUID itemId, String itemName, String qty, String looseQty, String discountPct, PosItemResponse item) {
}
