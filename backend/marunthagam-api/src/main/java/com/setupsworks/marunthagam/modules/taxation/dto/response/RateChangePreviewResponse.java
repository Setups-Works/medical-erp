package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RateChangePreview")
public record RateChangePreviewResponse(LocalDate effectiveFrom, UUID taxRateId, String rate, String cess,
        boolean applicable, List<RateChangeLineResponse> lines, RateChangeTotalsResponse totals) {
}
