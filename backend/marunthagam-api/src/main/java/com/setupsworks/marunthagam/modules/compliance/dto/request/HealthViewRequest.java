package com.setupsworks.marunthagam.modules.compliance.dto.request;

import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAccessPurpose;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(name = "HealthViewRequest")
public record HealthViewRequest(@NotNull(message = "Choose why you are viewing this.") PrescriptionAccessPurpose purpose) {
}
