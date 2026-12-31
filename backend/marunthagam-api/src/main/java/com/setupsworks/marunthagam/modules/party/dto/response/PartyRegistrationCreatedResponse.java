package com.setupsworks.marunthagam.modules.party.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code link} is shown here only: just its hash is kept. */
@Schema(name = "PartyRegistrationCreated")
public record PartyRegistrationCreatedResponse(PartyRegistrationDetailResponse registration, String link,
        boolean emailed) {
}
