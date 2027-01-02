package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** How many categories match the search, by status (the status filter itself does not change them). */
@Schema(name = "BatchCategoryCounts")
public record BatchCategoryCountsResponse(long activeCount, long inactiveCount) {
}
