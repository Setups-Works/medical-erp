package com.setupsworks.marunthagam.modules.party.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

/** Who the link is for. The service checks the fields, with its own messages. */
@Schema(name = "PartyRegistrationNew")
public record PartyRegistrationRequest(String recipientName, String recipientEmail, String kind, String note) {
}
