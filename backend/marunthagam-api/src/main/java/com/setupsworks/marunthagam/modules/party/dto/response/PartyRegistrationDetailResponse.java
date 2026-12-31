package com.setupsworks.marunthagam.modules.party.dto.response;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.dto.request.PartyCreateRequest;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code submitted}: the form as the party filled it, null until then. */
@Schema(name = "PartyRegistrationDetail")
public record PartyRegistrationDetailResponse(UUID id, String recipientName, String recipientEmail, String kind,
        String note, String status, Instant expiresAt, Instant createdAt, Instant submittedAt, Instant reviewedAt,
        String rejectReason, UUID partyId, PartyCreateRequest submitted, long version) {
}
