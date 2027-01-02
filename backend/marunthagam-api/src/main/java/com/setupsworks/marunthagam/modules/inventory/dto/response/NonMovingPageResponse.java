package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "NonMovingPage")
public record NonMovingPageResponse(List<NonMovingRowResponse> items, NonMovingClassTotalResponse dead, NonMovingClassTotalResponse slow, int deadDays, int slowWindowDays, int slowCoverDays, int page, int size, long totalItems, int totalPages) {
}
