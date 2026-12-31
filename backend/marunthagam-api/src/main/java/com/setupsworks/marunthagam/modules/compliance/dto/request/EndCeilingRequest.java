package com.setupsworks.marunthagam.modules.compliance.dto.request;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(name = "EndCeilingRequest")
public record EndCeilingRequest(@NotNull(message = "Choose the last day this ceiling price applies.") LocalDate validTo) {
}
