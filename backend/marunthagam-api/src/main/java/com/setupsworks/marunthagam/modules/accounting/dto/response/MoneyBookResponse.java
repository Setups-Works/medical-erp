package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The cash book or the bank book. */
@Schema(name = "MoneyBook")
public record MoneyBookResponse(String kind, LocalDate from, LocalDate to, List<String> ledgers, BalanceResponse opening,
        List<Entry> entries, String totalReceipts, String totalPayments, BalanceResponse closing, boolean truncated) {

    /** {@code counterName}: the other ledger of the voucher when there is exactly one. */
    @Schema(name = "MoneyBookEntry")
    public record Entry(LocalDate date, UUID voucherId, String voucherType, String narration, String sourceType,
            UUID sourceId, String ledgerName, String receipt, String payment, String counterName, int counterCount,
            BalanceResponse running) {
    }
}
