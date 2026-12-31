package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RateNoteSummary")
public record RateNoteSummaryResponse(UUID id, String side, String kind, String docNo, LocalDate docDate, UUID partyId, String partyName, UUID invoiceId, String invoiceNo, String taxable, String tax, String grandTotal, String settleMode,
        String notes, String status, String cancelReason, long version) {
}
