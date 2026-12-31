package com.setupsworks.marunthagam.modules.party.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * One line of the history. {@code kind} is TERMS_CHANGED, OVERRIDE_GRANTED, OVERRIDE_REVOKED or OVERRIDE_USED; the limit
 * / days columns fill for TERMS_CHANGED, {@code amount} for the override kinds.
 */
@Schema(name = "CreditHistoryEntry")
public record CreditHistoryResponse(UUID id, Instant at, String by, String kind, String summary, String oldLimit,
        String newLimit, Integer oldDays, Integer newDays, String amount, String reason, Integer oldMaxOpenBills,
        Integer newMaxOpenBills, Integer oldMaxBillAgeDays, Integer newMaxBillAgeDays) {
}
