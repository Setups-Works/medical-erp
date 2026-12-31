package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RegisterEntry")
public record RegisterEntryResponse(UUID id, String rxNumber, LocalDate rxDate, String schedule, UUID branchId,
        String branchName, String prescriberName, String prescriberAddress, String patientName,
        String patientAddress, List<RegisterSupplyResponse> lines, String saleNumber, LocalDate keepUntil) {
}
