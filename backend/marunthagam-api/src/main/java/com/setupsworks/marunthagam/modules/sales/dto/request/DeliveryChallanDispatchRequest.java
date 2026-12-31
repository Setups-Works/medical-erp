package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(name = "DeliveryChallanDispatchRequest")
public record DeliveryChallanDispatchRequest(
        @Schema(description = "A transporter of the master; leave out for own delivery") UUID transporterId,
        @Size(max = 20) @Schema(description = "Vehicle number, e.g. TN 09 AB 1234") String vehicleNo,
        @Size(max = DeliveryChallanRules.LR_MAX) String lrNo,
        @Schema(description = "Not before the challan date") LocalDate lrDate) {
}
