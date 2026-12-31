package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PrescriptionDetail")
public record PrescriptionDetailResponse(UUID id, UUID branchId, UUID invoiceId, String invoiceNumber,
        String schedule, String rxNumber, LocalDate rxDate, String patientName, Integer retentionYears,
        String retentionSource, LocalDate retentionStartDate, List<PrescriptionAttachmentResponse> attachments,
        UUID doctorId, String doctorName, String patientAddress, List<PrescriptionLineResponse> lines, Instant createdAt,
        long version) {
}
