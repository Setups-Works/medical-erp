package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The created party: enough for the page to open it. */
@Schema(name = "PartyCreated")
public record PartyCreatedResponse(UUID id, String type, String code, String name, long version) {
}
