package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DispatchCheckSummary")
public record DispatchCheckSummaryResponse(UUID id, UUID challanId, String challanNo, String customerName, String status,
        Instant startedAt, Instant completedAt, long version) {
}
