package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RateNotePage")
public record RateNotePageResponse(List<RateNoteSummaryResponse> items, int page, int size, long totalItems, int totalPages) {
}
