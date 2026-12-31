package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code stock}: the first lines; {@code stockLines}: how many there are. */
@Schema(name = "YearClosingDetail")
public record YearClosingResponse(YearResponse year, List<Ledger> ledgers, List<Stock> stock, long stockLines) {

    @Schema(name = "YearLedgerLine")
    public record Ledger(UUID ledgerId, String name, String kind, String balance, String side, String yearMovement) {
    }

    @Schema(name = "YearStockLine")
    public record Stock(UUID branchId, UUID itemId, String itemName, String qty, String value) {
    }
}
