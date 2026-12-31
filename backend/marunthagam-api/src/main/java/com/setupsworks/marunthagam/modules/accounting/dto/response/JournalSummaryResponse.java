package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "JournalSummary")
public record JournalSummaryResponse(UUID id, String kind, String docNo, LocalDate date, String branchName,
        String narration, String reference, String amount, int lines, String status, long version) {
}
