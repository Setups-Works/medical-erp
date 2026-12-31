package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the label print screen offers: sizes, fields and the most labels in one job (all from configuration). */
@Schema(name = "LabelOptions")
public record LabelOptionsResponse(List<LabelSize> sizes, List<LabelField> fields, int maxPerJob) {

    /** In millimetres. */
    @Schema(name = "LabelSize")
    public record LabelSize(String code, String label, String widthMm, String heightMm) {
    }

    @Schema(name = "LabelField")
    public record LabelField(String code, String label, boolean defaultOn) {
    }
}
