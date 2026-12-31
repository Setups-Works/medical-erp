package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RegisterPage")
public record RegisterPageResponse(List<RegisterEntryResponse> items, int page, int size, long totalItems, int totalPages,
        RegisterSummaryResponse summary) {
}
