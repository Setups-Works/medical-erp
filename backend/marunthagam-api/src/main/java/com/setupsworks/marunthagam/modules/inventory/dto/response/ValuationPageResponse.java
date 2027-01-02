package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.modules.inventory.dto.request.ValuationGroup;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope, with the lines called {@code groups}. */
@Schema(name = "ValuationPage")
public record ValuationPageResponse(LocalDate asOn, String method, ValuationGroup groupBy, List<ValuationLineResponse> groups,
        ValuationTotalsResponse totals, int page, int size, long totalItems, int totalPages) {
}
