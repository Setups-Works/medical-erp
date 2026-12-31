package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReplacementSupply")
public record ReplacementSupplyResponse(UUID id, UUID lineId, String itemName, UUID invoiceId, String invoiceNo, String qty, LocalDate suppliedOn) {
}
