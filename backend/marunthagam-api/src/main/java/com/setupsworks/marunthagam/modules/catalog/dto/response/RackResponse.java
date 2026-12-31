package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code itemCount} is how many medicines are kept on it. */
@Schema(name = "Rack")
public record RackResponse(UUID id, UUID branchId, String branchName, String code, String name, String note,
        boolean active, long itemCount, Instant updatedAt, long version) {
}
