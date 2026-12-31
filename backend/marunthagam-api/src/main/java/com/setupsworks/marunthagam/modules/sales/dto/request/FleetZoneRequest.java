package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "FleetZoneRequest")
public record FleetZoneRequest(@NotBlank(message = "Enter the name.") @Size(max = 60) String name,
        @NotEmpty(message = "Enter at least one PIN code.") @Size(max = 200, message = "Enter up to 200 PIN codes.") List<@NotNull @Pattern(regexp = "[1-9][0-9]{5}", message = "Enter 6-digit PIN codes.") String> pincodes,
        @NotNull(message = "Enter the charge, or 0.") @Pattern(regexp = "[0-9]{1,7}(\\.[0-9]{1,2})?", message = "Enter an amount.") String charge,
        @Pattern(regexp = "[0-9]{1,7}(\\.[0-9]{1,2})?", message = "Enter an amount.") String freeFrom, Boolean active) {
}
