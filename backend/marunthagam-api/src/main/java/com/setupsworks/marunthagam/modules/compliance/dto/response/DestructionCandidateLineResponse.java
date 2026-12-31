package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DestructionCandidateLine")
public record DestructionCandidateLineResponse(UUID lineId, int lineNo, UUID batchId, String itemName, String batchNo, LocalDate expiry, String writtenOff, String destroyed, String remaining) {
}
