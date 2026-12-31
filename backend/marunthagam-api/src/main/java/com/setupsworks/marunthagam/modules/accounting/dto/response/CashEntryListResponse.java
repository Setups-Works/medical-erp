package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code total} covers the whole period, not only the rows listed; {@code truncated}: more were left out. */
@Schema(name = "CashEntryList")
public record CashEntryListResponse(LocalDate from, LocalDate to, List<CashEntryResponse> items, String total,
        boolean truncated, List<Choice> accounts, List<Choice> moneyLedgers) {

    @Schema(name = "EntryChoice")
    public record Choice(UUID id, String name) {
    }
}
