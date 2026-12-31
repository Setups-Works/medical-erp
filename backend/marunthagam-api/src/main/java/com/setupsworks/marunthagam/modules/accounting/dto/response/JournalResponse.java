package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "JournalDetail")
public record JournalResponse(JournalSummaryResponse voucher, UUID branchId, String reverseReason, List<Line> lines) {

    @Schema(name = "JournalLine")
    public record Line(UUID ledgerId, String ledgerName, String debit, String credit) {
    }
}
