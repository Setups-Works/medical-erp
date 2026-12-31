package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OfflineBill")
public record OfflineBillResponse(UUID id, UUID deviceId, Instant issuedAt, Instant receivedAt, String status, String reasonCode,
        String reasonText, String docNo, boolean retryable, String resolution, String kind) {
}
