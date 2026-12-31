package com.setupsworks.marunthagam.modules.returns.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RateNoteRequest")
public record RateNoteRequest(String side, UUID invoiceId, List<RateNoteLineRequest> lines, String notes, String settleMode) {
}
