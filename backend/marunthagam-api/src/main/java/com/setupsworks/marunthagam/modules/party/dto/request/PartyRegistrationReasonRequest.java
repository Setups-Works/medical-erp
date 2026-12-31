package com.setupsworks.marunthagam.modules.party.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PartyRegistrationReasonRequest")
public record PartyRegistrationReasonRequest(String reason) {
}
