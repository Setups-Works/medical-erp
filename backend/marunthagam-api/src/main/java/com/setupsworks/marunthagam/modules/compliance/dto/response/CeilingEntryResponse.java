package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** Prices are decimal text with 4 decimals (numeric(18,4)). {@code status}: ACTIVE, UPCOMING or ENDED today. */
@Schema(name = "CeilingEntry")
public record CeilingEntryResponse(UUID id, UUID itemId, String itemName, String ceilingPrice, LocalDate validFrom,
        LocalDate validTo, String status, String notificationNo, LocalDate notificationDate, String note,
        Instant updatedAt, long version) {
}
