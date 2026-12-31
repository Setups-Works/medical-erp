package com.setupsworks.marunthagam.modules.accounting.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code differenceSide} is DR when debits exceed credits, CR when credits exceed debits, NIL when equal. */
@Schema(name = "OpeningBalanceCheck")
public record OpeningCheckResponse(Side ledgerAccounts, Side parties, Side total, String difference,
        String differenceSide, boolean balanced, boolean anyRecorded) {

    @Schema(name = "OpeningSide")
    public record Side(String debit, String credit) {
    }
}
