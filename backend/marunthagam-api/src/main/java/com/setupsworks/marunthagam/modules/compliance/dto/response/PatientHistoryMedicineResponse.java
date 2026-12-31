package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PatientHistoryMedicine")
public record PatientHistoryMedicineResponse(String drugName, BigDecimal quantity) {
}
