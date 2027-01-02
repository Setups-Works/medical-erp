package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockCountDetail")
public record StockCountDetailResponse(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, String scope, String status, String notes, Instant postedAt,
        String cancelReason, long version, long counted, long differences, String totalVarianceValue, List<StockCountLineResponse> lines) {
}
