package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** A unit a medicine is counted in. */
@Schema(name = "UnitRef")
public record UnitRefResponse(UUID id, String code, String name) {
}
