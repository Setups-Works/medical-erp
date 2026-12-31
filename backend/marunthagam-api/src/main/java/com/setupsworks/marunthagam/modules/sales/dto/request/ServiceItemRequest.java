package com.setupsworks.marunthagam.modules.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "ServiceItemRequest")
public record ServiceItemRequest(@NotBlank @Size(max = 100) String name, @NotNull @Pattern(regexp = "99[0-9]{4}") String sacCode,
        @NotNull @Size(max = 11) String rate, @Size(max = 6) String gstRate, boolean gstExempt, boolean active) {
}
