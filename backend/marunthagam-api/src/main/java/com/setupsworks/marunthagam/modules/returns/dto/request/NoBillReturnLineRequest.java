package com.setupsworks.marunthagam.modules.returns.dto.request;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "NoBillReturnLineRequest")
public record NoBillReturnLineRequest(@NotNull UUID batchId,
        @NotNull @Pattern(regexp = SalesReturnRules.QTY_PATTERN, message = SalesReturnRules.QTY_MESSAGE) String qty,
        @Size(max = 12) @Schema(description = "SALEABLE, NOT_SALEABLE or PENDING (default)") String restockState) {
}
