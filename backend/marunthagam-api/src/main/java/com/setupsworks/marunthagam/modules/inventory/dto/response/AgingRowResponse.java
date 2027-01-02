package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "AgingRow")
public record AgingRowResponse(UUID itemId, String itemCode, String itemName, String qty, String value, List<AgingCellResponse> cells) {
}
