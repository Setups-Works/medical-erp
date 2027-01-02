package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** What is left of the batch in damaged stock. */
@Schema(name = "DamagedMoveResult")
public record DamagedMoveResponse(String damagedQty) {
}
