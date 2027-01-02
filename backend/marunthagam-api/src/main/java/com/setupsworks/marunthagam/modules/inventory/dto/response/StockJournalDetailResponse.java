package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockJournalDetail")
public record StockJournalDetailResponse(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, String notes, String status,
        Instant reversedAt, String reverseReason, long version, List<StockJournalLineResponse> lines) {
}
