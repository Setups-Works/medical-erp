package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** One master as the API returns it; fields the kind doesn't carry are null. The commission is exact text. */
@Schema(name = "DocumentMaster")
public record DocumentMasterResponse(UUID id, String code, String name, String mobile, String email,
        String commissionPercent, String gstin, String body, boolean active, Instant updatedAt, long version,
        String pan) {
}
