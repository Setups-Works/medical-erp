package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A medicine with everything the edit form shows. {@code packQuantity} is a decimal string; {@code schedule} /
 * {@code rxRequired} are null until a pharmacist confirms them. {@code version} is also the response's ETag.
 * {@code discontinuedAt} / {@code discontinuedReason} / {@code replacement} are null unless the medicine is flagged
 * discontinued (CAT-28); {@code replacement} is also null when none was chosen. {@code mergedIntoId} /
 * {@code mergedIntoName} / {@code mergedAt} are set when it was merged into another: it is then read-only and inactive.
 */
@Schema(name = "ItemDetail")
public record ItemResponse(UUID id, String code, String name, String printName, String brand, String genericName,
        String composition, UUID manufacturerId, String manufacturerName, String dosageForm, String packType,
        String packQuantity, String packLabel, String schedule, String scheduleLabel, Boolean rxRequired,
        String hsnCode, String source, boolean active, LocalDate discontinuedAt, String discontinuedReason,
        Replacement replacement, Instant createdAt, Instant updatedAt, long version, UUID mergedIntoId,
        String mergedIntoName, Instant mergedAt, String marketedBy, NamedResponse category,
        NamedResponse therapeuticClass, UnitRefResponse packUnit) {

    /** The medicine suggested instead of a discontinued one. */
    @Schema(name = "ReplacementItem")
    public record Replacement(UUID id, String name) {
    }
}
