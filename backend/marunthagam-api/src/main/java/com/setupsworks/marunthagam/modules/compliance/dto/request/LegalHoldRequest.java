package com.setupsworks.marunthagam.modules.compliance.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(name = "LegalHoldRequest")
public record LegalHoldRequest(@NotNull Boolean legalHold) {
}
