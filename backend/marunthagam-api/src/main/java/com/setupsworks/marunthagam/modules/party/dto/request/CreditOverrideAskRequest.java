package com.setupsworks.marunthagam.modules.party.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

/** The service checks both, with its own messages. */
@Schema(name = "CreditOverrideAskRequest")
public record CreditOverrideAskRequest(String amount, String note) {
}
