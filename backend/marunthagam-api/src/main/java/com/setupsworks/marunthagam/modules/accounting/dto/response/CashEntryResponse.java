package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CashEntry")
public record CashEntryResponse(UUID id, LocalDate date, UUID accountId, String account, UUID moneyId,
        String paidThrough, String amount, String narration, boolean reversed) {
}
