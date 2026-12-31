package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "EwayPartB")
public record EwayPartBRequest(@NotNull @Size(max = 10) String transportMode, @Size(max = 10) String vehicleType, @Size(max = 20) String vehicleNo, @Size(max = 15) String transporterGstin,
        @Size(max = 200) String transporterName, @Size(max = 30) String transDocNo, LocalDate transDocDate, @NotNull Integer distanceKm) {
}
