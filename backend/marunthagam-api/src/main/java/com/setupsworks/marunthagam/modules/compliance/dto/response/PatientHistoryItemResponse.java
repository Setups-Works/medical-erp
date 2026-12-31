package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PatientHistoryItem")
public record PatientHistoryItemResponse(UUID id, LocalDate rxDate, String schedule, String rxNumber, UUID branchId, String invoiceNumber, String doctorName, List<PatientHistoryMedicineResponse> medicines) {
}
