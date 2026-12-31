package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code unclassifiedItemCount}: medicines with no schedule yet. */
@Schema(name = "DrugScheduleList")
public record DrugScheduleListResponse(List<DrugScheduleResponse> items, long unclassifiedItemCount) {
}
