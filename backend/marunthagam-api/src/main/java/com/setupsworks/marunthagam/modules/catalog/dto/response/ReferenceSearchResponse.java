package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.math.BigDecimal;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** Matches of the medicine reference (CAT-24) and what the provider guessed. */
@Schema(name = "ReferenceSearch")
public record ReferenceSearchResponse(String query, int total, List<Hit> hits, Notes notes, String source) {

    @Schema(name = "ReferenceNotes")
    public record Notes(boolean fuzzy, String searchedAs, boolean unitIgnored, List<String> ignored) {
    }

    @Schema(name = "ReferenceHit")
    public record Hit(String productId, String name, String composition, String dosageForm, String manufacturer,
            String packaging, BigDecimal mrp) {
    }
}
