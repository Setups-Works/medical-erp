package com.setupsworks.marunthagam.modules.catalog.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;

/** The lines can't change: add a new composition instead. */
@Schema(name = "CompositionStatusRequest")
public record UpdateCompositionRequest(@NotNull Boolean active) {
}
