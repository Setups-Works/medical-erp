package com.setupsworks.marunthagam.modules.compliance.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "NewDestructionLine")
public record NewDestructionLineRequest(UUID adjustmentLineId, String qty) {
}
