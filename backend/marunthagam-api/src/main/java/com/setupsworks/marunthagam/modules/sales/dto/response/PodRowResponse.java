package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PodRow")
public record PodRowResponse(UUID id, String docNo, LocalDate docDate, String customerName, String state, String lrNo, String transporterName, java.time.Instant dispatchedAt, java.time.Instant deliveredAt,
        String receivedBy, int days) {
}
