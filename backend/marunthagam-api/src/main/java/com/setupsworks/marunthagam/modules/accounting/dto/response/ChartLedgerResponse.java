package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChartLedger")
public record ChartLedgerResponse(UUID id, String code, String name, String kind, UUID groupId, boolean system,
        boolean party, String openingAmount, String openingSide) {
}
