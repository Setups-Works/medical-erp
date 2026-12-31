package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Choice")
public record SalesChoiceResponse(UUID id, String name, boolean active) {
}
