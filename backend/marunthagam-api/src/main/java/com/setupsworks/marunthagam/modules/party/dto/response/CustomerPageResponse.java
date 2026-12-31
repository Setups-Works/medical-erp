package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope. */
@Schema(name = "CustomerPage")
public record CustomerPageResponse(List<CustomerSummaryResponse> items, int page, int size, long totalItems,
        int totalPages) {
}
