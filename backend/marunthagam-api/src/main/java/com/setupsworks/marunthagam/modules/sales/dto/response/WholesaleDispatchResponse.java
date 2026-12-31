package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "WholesaleDispatch")
public record WholesaleDispatchResponse(String orderNo, LocalDate orderDate, String lrNo, LocalDate lrDate, UUID transporterId, String transporterName, String vehicleNo, Integer cases, String weightKg, long version) {
}
