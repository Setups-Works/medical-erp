package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "DeliveryChallanLrRequest")
public record DeliveryChallanLrRequest(@NotNull @Size(min = 1, max = DeliveryChallanRules.LR_MAX) String lrNo,
        @Schema(description = "Not before the challan date") LocalDate lrDate) {
}
