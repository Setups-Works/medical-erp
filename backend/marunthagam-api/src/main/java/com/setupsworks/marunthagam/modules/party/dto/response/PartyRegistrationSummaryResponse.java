package com.setupsworks.marunthagam.modules.party.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PartyRegistrationSummary")
public record PartyRegistrationSummaryResponse(UUID id, String recipientName, String recipientEmail, String kind,
        String status, Instant expiresAt, Instant createdAt, Instant submittedAt, String submittedName,
        String submittedGstin) {
}
