package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code itemCount}: medicines whose brand text equals this name (medicines are not linked to brands yet). */
@Schema(name = "Brand")
public record BrandResponse(UUID id, String name, UUID manufacturerId, String manufacturerName, UUID marketerId,
        String marketerName, long itemCount, boolean active, Instant updatedAt, long version) {
}
