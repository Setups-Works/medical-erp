package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "BatchCategory")
public record BatchCategoryResponse(UUID id, String code, String name, String description, boolean active,
        Instant updatedAt, long version) {
}
