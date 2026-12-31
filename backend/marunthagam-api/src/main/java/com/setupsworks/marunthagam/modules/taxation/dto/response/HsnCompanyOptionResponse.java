package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "HsnCompanyOption")
public record HsnCompanyOptionResponse(UUID id, String name, String gstin, boolean primary) {
}
