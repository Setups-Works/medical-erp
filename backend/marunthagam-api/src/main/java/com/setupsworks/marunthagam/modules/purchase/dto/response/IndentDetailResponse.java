package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentDetail")
public record IndentDetailResponse(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, LocalDate neededBy,
        String source, String status, String notes, Instant submittedAt, Instant cancelledAt, String cancelReason,
        long version, List<IndentLineResponse> lines) {
}
