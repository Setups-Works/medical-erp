package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** A manufacturer to pick. */
@Schema(name = "ManufacturerOption")
public record ManufacturerOptionResponse(UUID id, String name) {
}
