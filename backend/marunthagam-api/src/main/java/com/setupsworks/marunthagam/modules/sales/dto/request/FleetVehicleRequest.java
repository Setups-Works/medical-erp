package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "FleetVehicleRequest")
public record FleetVehicleRequest(@NotBlank(message = "Enter the name.") @Size(max = 60) String name,
        @NotBlank(message = "Choose the kind of vehicle.") @Size(max = 20) String kind,
        @Pattern(regexp = "|[A-Za-z0-9 -]{4,20}", message = "Enter a registration number like TN 09 AB 1234.") String registrationNo,
        LocalDate insuranceUntil, LocalDate pollutionUntil, Boolean active) {
}
