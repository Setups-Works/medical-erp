package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DeletionRequest")
public record DeletionRequestResponse(UUID id, UUID customerId, String customerName, LocalDate requestedOn, String note,
        String status, String decisionNote) {
}
