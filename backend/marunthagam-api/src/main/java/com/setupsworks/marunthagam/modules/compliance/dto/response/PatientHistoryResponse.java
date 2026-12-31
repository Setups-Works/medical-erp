package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.Instant;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PatientHistory")
public record PatientHistoryResponse(boolean consentRecorded, Instant consentAt, String consentVersion, String customerName, List<PatientHistoryItemResponse> items, int page, int size, long totalItems, int totalPages) {
}
