package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** One voucher with every line, for the drill-down from a ledger entry; sourceType / sourceId name the document that made it. */
@Schema(name = "VoucherView")
public record VoucherResponse(UUID id, LocalDate date, String voucherType, String narration, String sourceType,
        UUID sourceId, UUID branchId, String total, List<Line> lines) {

    @Schema(name = "VoucherLine")
    public record Line(int lineNo, UUID ledgerId, String ledgerCode, String ledgerName, String debit, String credit) {
    }
}
