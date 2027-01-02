package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "MrpRevision")
public record MrpRevisionResponse(UUID id, UUID itemId, String itemName, String batchNo, String newMrp, String newPtr, String newPts, LocalDate effectiveFrom,
        String reason, @Schema(description = "SCHEDULED, APPLIED or CANCELLED") String status, Instant appliedAt, Instant createdAt, String createdByName,
        List<MrpRevisionLineResponse> lines) {
}
