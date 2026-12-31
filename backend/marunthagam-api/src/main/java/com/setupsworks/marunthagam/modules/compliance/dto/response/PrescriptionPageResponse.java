package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PrescriptionPage")
public record PrescriptionPageResponse(List<PrescriptionSummaryResponse> items, int page, int size, long totalItems,
        int totalPages, boolean legalHold) {
}
