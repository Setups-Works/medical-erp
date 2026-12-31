package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ScheduleXCopy")
public record ScheduleXCopyResponse(UUID prescriptionId, String rxNumber, LocalDate rxDate, String invoiceNumber, String doctorName,
        String fileReference, LocalDate retainUntil) {
}
