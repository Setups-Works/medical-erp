package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "FastMovingPage")
public record FastMovingPageResponse(List<FastMovingRowResponse> items, List<FastMovingClassTotalResponse> classes, FastMovingFlowResponse flow, LocalDate from, LocalDate to, String by, int aPercent, int bPercent, int page, int size, long totalItems,
        int totalPages) {
}
