package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "DeliveryChallanCreateRequest")
public record DeliveryChallanCreateRequest(
        @NotNull UUID orderId,
        @NotNull @Min(1) @Max(DeliveryChallanRules.PARCELS_MAX) @Schema(description = "Number of parcels (cases)") Integer parcels,
        @Size(max = DeliveryChallanRules.NOTES_MAX) String notes,
        @NotEmpty @Valid List<DeliveryChallanLineRequest> lines) {
}
