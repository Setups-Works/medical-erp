package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** One page of the Medicine list (API_GUIDELINES.md page envelope). */
@Schema(name = "ItemPage")
public record ItemPageResponse(List<Summary> items, int page, int size, long totalItems, int totalPages) {

    /**
     * One medicine in the list. {@code packQuantity} is a decimal string (loose units can be fractional).
     * {@code schedule} / {@code rxRequired} are null until a pharmacist confirms them. {@code discontinued} is the
     * CAT-28 flag (the medicine stays active and listed; the screen shows a badge).
     */
    @Schema(name = "ItemSummary")
    public record Summary(UUID id, String code, String name, String brand, String genericName, String composition,
            UUID manufacturerId, String manufacturerName, String dosageForm, String packType, String packQuantity,
            String packLabel, String schedule, String scheduleLabel, Boolean rxRequired, String hsnCode,
            String source, boolean active, boolean discontinued, Instant updatedAt) {
    }
}
