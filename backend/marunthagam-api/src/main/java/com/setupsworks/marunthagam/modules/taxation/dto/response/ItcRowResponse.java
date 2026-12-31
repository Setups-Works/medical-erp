package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ItcRow")
public record ItcRowResponse(UUID invoiceId, boolean note, String invoiceNo, LocalDate date, String gstin, String supplier,
        String taxable, String tax, boolean eligible, String reason) {
}
