package com.setupsworks.marunthagam.modules.inventory.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

/** Limits follow stock_adjustment (V202612051200); the line count limit is configuration, checked in the service. */
@Schema(name = "NewAdjustmentRequest")
public record StockAdjustmentRequest(
        @NotBlank @Pattern(regexp = "[A-Z0-9_]{1,20}") String reasonCode,
        @NotBlank @Size(max = 200) @Pattern(regexp = "[^\\p{Cntrl}]*") String note,
        @NotEmpty @Valid List<StockAdjustmentLineRequest> lines) {
}
