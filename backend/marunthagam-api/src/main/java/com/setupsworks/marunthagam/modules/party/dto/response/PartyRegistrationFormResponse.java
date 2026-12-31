package com.setupsworks.marunthagam.modules.party.dto.response;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the party's own form needs. */
@Schema(name = "PartyRegistrationPublicForm")
public record PartyRegistrationFormResponse(String business, String recipientName, String kind, Instant expiresAt,
        PartyOptionsResponse options) {
}
