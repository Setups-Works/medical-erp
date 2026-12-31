package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "JournalPage")
public record JournalPageResponse(List<JournalSummaryResponse> items, int page, int size, long totalItems,
        int totalPages) {
}
