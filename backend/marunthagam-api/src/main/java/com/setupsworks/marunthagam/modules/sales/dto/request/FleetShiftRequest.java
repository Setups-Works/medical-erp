package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "FleetShiftRequest")
public record FleetShiftRequest(@NotBlank(message = "Enter the name.") @Size(max = 60) String name,
        @NotNull @Pattern(regexp = "([01][0-9]|2[0-3]):[0-5][0-9]", message = "Enter a time like 09:00.") String startsAt,
        @NotNull @Pattern(regexp = "([01][0-9]|2[0-3]):[0-5][0-9]", message = "Enter a time like 09:00.") String endsAt,
        @NotEmpty(message = "Choose at least one day.") @Size(max = 7) List<@NotNull @Min(1) @Max(7) Integer> days, Boolean active) {
}
