package com.setupsworks.marunthagam.modules.compliance.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "ScheduleXCopyRequest")
public record ScheduleXCopyRequest(@NotNull UUID prescriptionId, @NotBlank @Size(max = 80) String fileReference) {
}
