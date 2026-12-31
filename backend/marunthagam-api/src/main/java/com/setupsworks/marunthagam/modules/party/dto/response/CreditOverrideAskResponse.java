package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CreditOverrideAsk")
public record CreditOverrideAskResponse(UUID requestId) {
}
