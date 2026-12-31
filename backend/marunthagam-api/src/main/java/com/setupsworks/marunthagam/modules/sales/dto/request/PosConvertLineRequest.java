package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "PosConvertLine")
public record PosConvertLineRequest(@NotNull UUID itemId, @NotNull UUID batchId, @Size(max = 14) String qty, @Size(max = 10) String looseQty) {
}
