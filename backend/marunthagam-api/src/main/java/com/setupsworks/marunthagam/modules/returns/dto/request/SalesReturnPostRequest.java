package com.setupsworks.marunthagam.modules.returns.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "SalesReturnPostRequest")
public record SalesReturnPostRequest(@NotNull @Size(min = 1, max = 30)
        @Schema(description = "REFUND, ADJUST_OUTSTANDING or CARRY_FORWARD") String settleMode) {
}
