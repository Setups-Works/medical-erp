package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "BannedDrug")
public record BannedDrugResponse(UUID id, String kind, String title, UUID itemId, String itemName, String batchNo,
        String referenceNo, LocalDate notifiedOn, String sourceNote, String reason, String status,
        LocalDate liftedOn, String liftedNote, Instant createdAt, Instant updatedAt, long version) {
}
