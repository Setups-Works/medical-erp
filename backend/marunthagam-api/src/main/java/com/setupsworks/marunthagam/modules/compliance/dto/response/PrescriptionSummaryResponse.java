package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PrescriptionSummary")
public record PrescriptionSummaryResponse(UUID id, UUID branchId, UUID invoiceId, String invoiceNumber,
        String schedule, String rxNumber, LocalDate rxDate, Integer retentionYears, String retentionSource,
        LocalDate retentionStartDate, long attachments, UUID doctorId, String doctorName, Instant createdAt,
        long version) {
}
