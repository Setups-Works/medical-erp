package com.setupsworks.marunthagam.modules.accounting.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The id is the client's, so a repeat returns the same voucher. */
@Schema(name = "JournalRequest")
public record JournalRequest(UUID id, UUID branchId, String kind, LocalDate date, String narration, String reference,
        List<Line> lines) {

    @Schema(name = "JournalLineRequest")
    public record Line(UUID ledgerId, String side, String amount) {
    }
}
