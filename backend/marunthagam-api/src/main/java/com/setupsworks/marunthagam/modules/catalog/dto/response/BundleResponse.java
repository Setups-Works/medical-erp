package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Bundle")
public record BundleResponse(UUID id, String code, String name, String barcode, boolean active,
        List<Component> components, Instant updatedAt, long version) {

    /** A component with its medicine's state now; {@code qty} is decimal text ("2", "0.5"). */
    @Schema(name = "BundleComponent")
    public record Component(UUID itemId, String itemName, String itemCode, boolean itemActive,
            boolean itemDiscontinued, String qty) {
    }
}
