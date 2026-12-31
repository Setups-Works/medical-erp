package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code closeBlocker}: why the year can't be closed now; null when it can, or is closed already. */
@Schema(name = "FinancialYear")
public record YearResponse(UUID id, UUID companyId, String companyName, LocalDate startDate, LocalDate endDate,
        String status, boolean ended, boolean hasNext, boolean canClose, String closeBlocker, boolean canReopen,
        long version, Closing closing) {

    @Schema(name = "YearClosingSummary")
    public record Closing(UUID id, String status, String income, String expense, String netProfit, String stockValue,
            int ledgers, Instant closedAt, Instant reopenedAt, String reopenReason, String note) {
    }
}
