package com.setupsworks.marunthagam.modules.compliance.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "NewDestruction")
public record NewDestructionRequest(UUID adjustmentId, LocalDate destroyedOn, String reasonCode, String methodCode, String location, String agency, String notes, List<NewDestructionLineRequest> lines, List<NewDestructionWitnessRequest> witnesses) {
}
