package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RateChangeSummary")
public record RateChangeSummaryResponse(UUID id, LocalDate effectiveFrom, String rate, String cess, int hsnCount,
        String notes, Instant createdAt, String createdByName) {
}
