package com.setupsworks.marunthagam.modules.party.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** One customer or retailer in the list; {@code type} is CUSTOMER or RETAILER. */
@Schema(name = "CustomerSummary")
public record CustomerSummaryResponse(UUID id, String type, String code, String name, String printName, String gstin,
        String stateCode, String phone, Integer creditDays, boolean active, Instant updatedAt, long version) {
}
