package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "BankEntry")
public record BankEntryResponse(UUID id, UUID voucherId, LocalDate date, String voucherType, String narration,
        UUID ledgerId, String ledgerName, String receipt, String payment, LocalDate clearedOn) {
}
