package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GrnCheckSummary")
public record GrnCheckSummaryResponse(UUID id, UUID receiptId, String receiptNo, String supplierName, String status,
        Instant startedAt, Instant completedAt, long version) {
}
