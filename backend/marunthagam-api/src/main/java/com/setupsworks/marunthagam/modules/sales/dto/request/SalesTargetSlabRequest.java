package com.setupsworks.marunthagam.modules.sales.dto.request;

import com.setupsworks.marunthagam.modules.sales.domain.SalesTargetRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@Schema(name = "SalesTargetSlabRequest")
public record SalesTargetSlabRequest(@NotNull @Pattern(regexp = SalesTargetRules.FROM_PATTERN, message = SalesTargetRules.FROM_MESSAGE) String fromPercent,
        @NotNull @Pattern(regexp = SalesTargetRules.AMOUNT_PATTERN, message = SalesTargetRules.AMOUNT_MESSAGE) String reward) {
}
