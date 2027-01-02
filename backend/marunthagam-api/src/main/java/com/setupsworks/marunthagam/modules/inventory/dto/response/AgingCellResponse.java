package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "AgingCell")
public record AgingCellResponse(int index, String qty, String value) {
}
