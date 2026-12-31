package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.BundleRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@Schema(name = "BundleComponentRequest")
public record BundleComponentRequest(
        @NotNull UUID itemId,
        @NotNull @Pattern(regexp = BundleRules.QTY_PATTERN, message = BundleRules.QTY_MESSAGE)
        @Schema(description = "Decimal text above 0, below 100000, up to 4 decimals, e.g. \"2\" or \"0.5\"")
        String qty) {
}
