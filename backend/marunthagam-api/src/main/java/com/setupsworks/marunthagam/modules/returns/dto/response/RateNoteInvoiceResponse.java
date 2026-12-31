package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RateNoteInvoice")
public record RateNoteInvoiceResponse(UUID id, String side, String docNo, LocalDate docDate, String partyName, String grandTotal, String split, List<RateNoteBucketResponse> buckets) {
}
