package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** A master a medicine points at. */
@Schema(name = "Named")
public record NamedResponse(UUID id, String name) {
}
