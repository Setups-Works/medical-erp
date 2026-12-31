package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PartyIssue")
public record PartyIssueResponse(UUID id, String partyType, String code, String name, String gstin, String stateCode,
        String issue, String message) {
}
