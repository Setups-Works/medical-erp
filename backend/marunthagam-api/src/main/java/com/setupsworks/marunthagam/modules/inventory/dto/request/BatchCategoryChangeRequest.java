package com.setupsworks.marunthagam.modules.inventory.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "BatchCategoryRequest")
public record BatchCategoryChangeRequest(@Schema(description = "A batch category id, or null to remove the category") UUID categoryId) {
}
