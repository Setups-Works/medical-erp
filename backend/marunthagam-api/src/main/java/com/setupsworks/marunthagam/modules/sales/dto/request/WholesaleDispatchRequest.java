package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;

@Schema(name = "WholesaleDispatchRequest")
public record WholesaleDispatchRequest(@Size(max = 40) String orderNo, @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate orderDate, @Size(max = 30) String lrNo,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate lrDate, UUID transporterId, @Size(max = 200) String transporterName, @Size(max = 20) String vehicleNo, Integer cases,
        @Size(max = 14) String weightKg) {
}
