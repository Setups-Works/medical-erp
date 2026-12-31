package com.setupsworks.marunthagam.modules.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "EwayCancelRequest")
public record EwayCancelRequest(@NotNull @Size(min = 1, max = 200) String reason) {
}
