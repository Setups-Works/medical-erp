package com.setupsworks.marunthagam.modules.party.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** One supplier in the list. */
@Schema(name = "SupplierSummary")
public record SupplierSummaryResponse(UUID id, String code, String name, String printName, String gstin,
        String stateCode, String phone, Integer creditDays, boolean active, Instant updatedAt, long version) {
}
