package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "EwayGeneratedRequest")
public record EwayGeneratedRequest(@NotNull @Size(max = 20) String ewbNo, @NotNull LocalDate generatedOn, @NotNull LocalDate validUntil) {
}
