package com.setupsworks.marunthagam.modules.party.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;

@Schema(name = "PartyWhatsappConsentRequest")
public record WhatsappConsentRequest(@NotNull Boolean agreed) {
}
