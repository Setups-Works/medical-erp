package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RestrictedAlertPage")
public record RestrictedAlertPageResponse(List<RestrictedAlertRowResponse> items, int page, int size, long totalItems,
        int totalPages, RestrictedAlertSummaryResponse summary) {
}
