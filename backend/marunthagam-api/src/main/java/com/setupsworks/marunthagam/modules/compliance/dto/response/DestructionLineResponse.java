package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DestructionLine")
public record DestructionLineResponse(UUID id, int lineNo, UUID adjustmentLineId, UUID batchId, String itemName, String batchNo, LocalDate expiry, String qty) {
}
