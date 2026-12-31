package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Salt")
public record SaltResponse(UUID id, String name, boolean active, Instant updatedAt, long version) {
}
