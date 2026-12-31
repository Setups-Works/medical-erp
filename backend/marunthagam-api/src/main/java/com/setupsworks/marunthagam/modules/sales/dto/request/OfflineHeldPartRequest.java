package com.setupsworks.marunthagam.modules.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@Schema(name = "OfflineHeldPart")
public record OfflineHeldPartRequest(@Min(0) @Max(4095) int no, @NotNull @Pattern(regexp = "[A-Za-z0-9_-]{0,64}") String hash) {
}
