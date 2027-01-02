package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "BatchMovement")
public record BatchMovementResponse(UUID id, Instant occurredAt, String movementType, String qtyChange, String sourceType,
        String sourceNo) {
}
