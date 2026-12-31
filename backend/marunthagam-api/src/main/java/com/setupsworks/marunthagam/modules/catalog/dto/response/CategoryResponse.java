package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code parentId} and {@code parentName} are null for a top-level group. {@code version} is also the ETag. */
@Schema(name = "Category")
public record CategoryResponse(UUID id, String kind, UUID parentId, String parentName, String name, boolean active,
        String maxDiscountPct, Instant updatedAt, long version) {
}
