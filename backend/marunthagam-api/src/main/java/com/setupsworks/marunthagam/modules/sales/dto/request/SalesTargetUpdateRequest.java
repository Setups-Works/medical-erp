package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.modules.sales.domain.IncentiveType;
import com.setupsworks.marunthagam.modules.sales.domain.SalesTargetRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "SalesTargetUpdateRequest")
public record SalesTargetUpdateRequest(@NotNull @Pattern(regexp = SalesTargetRules.AMOUNT_PATTERN, message = SalesTargetRules.AMOUNT_MESSAGE) String target,
        @NotNull LocalDate from, @NotNull LocalDate to, IncentiveType incentiveType,
        @Size(max = SalesTargetRules.MAX_SLABS) List<@Valid @NotNull SalesTargetSlabRequest> slabs, @Size(max = SalesTargetRules.NOTES_MAX) String notes) {
}
