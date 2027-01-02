package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "FastMovingRow")
public record FastMovingRowResponse(int rank, UUID itemId, String itemCode, String itemName, String abc, String soldQty, String soldValue, String share, String cumulativeShare, String opening, String in,
        String out, String closing) {
}
