package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** What a merge would do, side by side. */
@Schema(name = "PartyMergePreview")
public record PartyMergePreviewResponse(String kind, Side keep, Side merge, List<Field> fields, boolean gstinDiffers,
        List<Link> links) {

    @Schema(name = "PartyMergeSide")
    public record Side(UUID id, String code, String name, String gstin, String city, boolean active, long version) {
    }

    /** One row of the side-by-side table; {@code differs} is true when the two values are not the same. */
    @Schema(name = "PartyMergeField")
    public record Field(String key, String label, String keepValue, String mergeValue, boolean differs) {
    }

    /** What a merge would move: {@code mergeCount} rows of the duplicate; {@code moves} false = they stay on it. */
    @Schema(name = "PartyMergeLink")
    public record Link(String key, String label, long keepCount, long mergeCount, boolean moves) {
    }
}
