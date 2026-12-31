package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;

import com.setupsworks.marunthagam.modules.sales.domain.SubStockistRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "SubStockistUpdateRequest")
public record SubStockistUpdateRequest(@NotNull LocalDate startDate,
        @Pattern(regexp = "^$|" + SubStockistRules.PERCENT_PATTERN, message = SubStockistRules.PERCENT_MESSAGE) String commissionPercent,
        @Size(max = SubStockistRules.TERRITORY_MAX) String territory, @Size(max = SubStockistRules.NOTES_MAX) String notes,
        @NotNull Boolean active) {
}
