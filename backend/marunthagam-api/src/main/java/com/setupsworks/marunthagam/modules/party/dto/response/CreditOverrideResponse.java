package com.setupsworks.marunthagam.modules.party.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code status}: ACTIVE (can still be used now), USED, REVOKED or EXPIRED. Money is a decimal string. */
@Schema(name = "CreditOverride")
public record CreditOverrideResponse(UUID id, String amount, Instant validUntil, String reason, String status,
        String grantedBy, Instant grantedAt, String revokedBy, Instant revokedAt, Instant usedAt,
        UUID usedDocumentId, String usedAmount) {
}
