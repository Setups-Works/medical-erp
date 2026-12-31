package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "DeliveryRiderRequest")
public record DeliveryRiderRequest(@NotNull UUID branchId, @NotBlank(message = "Enter the name.") @Size(max = 100) String name,
        @NotNull @Pattern(regexp = "[6-9][0-9]{9}", message = "Enter a 10-digit mobile number.") String phone) {
}
