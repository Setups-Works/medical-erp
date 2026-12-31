package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code name} is the lines in words, by salt name: "Caffeine 50 mg + Paracetamol 650 mg". */
@Schema(name = "Composition")
public record CompositionResponse(UUID id, String name, List<Line> lines, boolean active, Instant updatedAt,
        long version) {

    @Schema(name = "CompositionLine")
    public record Line(UUID saltId, String saltName, String strength, String unit, String unitLabel) {
    }
}
