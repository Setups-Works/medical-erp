package com.setupsworks.marunthagam.modules.party.domain;

import java.math.BigDecimal;

/** A customer's own credit terms (PTY-07); null = not set, so the group's apply. 0 for the limit means "no credit". */
public record CreditTerms(BigDecimal limit, Integer days, Integer maxOpenBills, Integer maxBillAgeDays) {
}
