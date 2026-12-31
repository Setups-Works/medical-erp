package com.setupsworks.marunthagam.modules.returns.dto.request;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "SalesReturnLineRequest")
public record SalesReturnLineRequest(
        @NotNull UUID salesLineId,
        @NotNull @Pattern(regexp = SalesReturnRules.QTY_PATTERN, message = SalesReturnRules.QTY_MESSAGE)
        @Schema(description = "Above 0, up to 4 decimals, decimal text") String qty,
        @Size(max = 12) @Schema(description = "SALEABLE, NOT_SALEABLE or PENDING (default)")
        String restockState) {
}
