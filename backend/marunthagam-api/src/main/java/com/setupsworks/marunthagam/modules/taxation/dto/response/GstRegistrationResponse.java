package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GstRegistration")
public record GstRegistrationResponse(UUID id, String legalName, String tradeName, String gstin, String registrationType,
        String registrationTypeLabel, String stateCode, String stateName, String pan, boolean primary) {
}
