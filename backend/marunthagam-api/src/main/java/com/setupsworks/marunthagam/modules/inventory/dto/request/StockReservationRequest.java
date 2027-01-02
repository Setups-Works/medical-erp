package com.setupsworks.marunthagam.modules.inventory.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;

@Schema(name = "StockReservationReserveRequest")
public record StockReservationRequest(UUID branchId, UUID itemId, @Size(max = 20) String qty, @Size(max = 200) String reference,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiresOn) {
}
