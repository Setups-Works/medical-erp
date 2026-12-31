package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** Substitutes of a medicine (CAT-09); {@code unavailableReason} says why there is no lookup, null when there is. */
@Schema(name = "ItemSubstitutes")
public record ItemSubstitutesResponse(Source item, String unavailableReason, List<Substitute> items,
        boolean truncated) {

    @Schema(name = "SubstituteSource")
    public record Source(UUID id, String name, String composition, String dosageForm) {
    }

    @Schema(name = "Substitute")
    public record Substitute(UUID id, String code, String name, String brand, String manufacturerName,
            String packLabel, String schedule, String scheduleLabel, Boolean rxRequired, boolean scheduleDiffers,
            boolean discontinued) {
    }
}
