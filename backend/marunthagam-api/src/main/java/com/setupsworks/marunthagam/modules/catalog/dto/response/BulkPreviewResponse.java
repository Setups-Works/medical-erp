package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What a change would do. {@code affectedCount} = medicines that would change, {@code unchangedCount} = matched medicines
 * that already have the new values; the sample is the first rows by name.
 */
@Schema(name = "BulkPreview")
public record BulkPreviewResponse(int affectedCount, int unchangedCount, boolean approvalRequired, int threshold,
        int maxRows, List<SampleRow> sample) {

    @Schema(name = "BulkSampleRow")
    public record SampleRow(UUID id, String name, String code, Map<String, String> before,
            Map<String, String> after) {
    }
}
