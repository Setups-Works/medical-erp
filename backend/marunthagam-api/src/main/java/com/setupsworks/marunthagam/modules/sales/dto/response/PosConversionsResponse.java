package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code prescriptionOnly}: medicines left alone because they need a prescription. */
@Schema(name = "PosConversions")
public record PosConversionsResponse(List<PosConversionResponse> items, String totalSaving, List<String> prescriptionOnly) {
}
