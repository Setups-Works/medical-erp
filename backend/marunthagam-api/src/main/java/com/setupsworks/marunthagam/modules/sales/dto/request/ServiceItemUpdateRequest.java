package com.setupsworks.marunthagam.modules.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

@Schema(name = "ServiceItemUpdate")
public record ServiceItemUpdateRequest(@NotNull @Valid ServiceItemRequest service, @NotNull @Min(0) Long version) {
}
