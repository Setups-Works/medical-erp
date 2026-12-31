package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RateChange")
public record RateChangeResponse(UUID id, LocalDate effectiveFrom, UUID taxRateId, String rate, String cess, int hsnCount,
        String notes, Instant createdAt, String createdByName, List<RateChangeLineResponse> lines, RateChangeTotalsResponse totals) {
}
