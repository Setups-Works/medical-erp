package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** One page of the discontinued medicines (API_GUIDELINES.md page envelope). */
@Schema(name = "DiscontinuedPage")
public record DiscontinuedPageResponse(List<Row> items, int page, int size, long totalItems, int totalPages) {

    /** One flagged medicine. {@code version} is what resume sends back in If-Match. */
    @Schema(name = "DiscontinuedItem")
    public record Row(UUID id, String code, String name, UUID manufacturerId, String manufacturerName,
            boolean active, LocalDate discontinuedAt, String reason, ItemResponse.Replacement replacement,
            long version) {
    }
}
