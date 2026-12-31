package com.setupsworks.marunthagam.modules.party.dto.response;

import java.time.Instant;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** Where a customer stands against their credit rules, for the billing screens. */
@Schema(name = "CreditStanding")
public record CreditStandingResponse(String outstanding, String overdue, String creditLimit, Integer creditDays,
        int openBills, Integer maxOpenBills, Long oldestBillDays, Integer maxBillAgeDays, Integer averagePaymentDays,
        List<String> warnings, String overrideAmount, Instant overrideUntil) {
}
