package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "LedgerBook")
public record LedgerBookResponse(UUID id, String code, String name, String kind, LocalDate from, LocalDate to,
        BalanceResponse opening, List<Entry> entries, BalanceResponse closing, boolean truncated) {

    @Schema(name = "EntryView")
    public record Entry(LocalDate date, UUID voucherId, String voucherType, String narration, String sourceType,
            UUID sourceId, String debit, String credit, BalanceResponse running) {
    }
}
