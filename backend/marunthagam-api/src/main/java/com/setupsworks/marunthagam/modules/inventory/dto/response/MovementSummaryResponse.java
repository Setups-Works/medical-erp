package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** Over the whole filtered set: {@code outQty} is a positive number, {@code netQty = inQty - outQty}. */
@Schema(name = "MovementSummary")
public record MovementSummaryResponse(String inQty, String outQty, String netQty, long movementCount) {
}
