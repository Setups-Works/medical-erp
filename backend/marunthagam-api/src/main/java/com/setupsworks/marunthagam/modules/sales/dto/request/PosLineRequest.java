package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "PosLineRequest")
public record PosLineRequest(@NotNull UUID itemId, @NotNull UUID batchId, @Size(max = 14) String qty,
        @Size(max = 10) String looseQty, @Size(max = 6) String discountPct, @Size(max = 200) String fefoReason, UUID convertedFromItemId) {
}
