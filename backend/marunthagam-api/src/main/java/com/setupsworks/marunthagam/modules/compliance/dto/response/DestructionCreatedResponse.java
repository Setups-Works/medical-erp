package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DestructionCreated")
public record DestructionCreatedResponse(StockDestructionResponse destruction, boolean replayed) {
}
