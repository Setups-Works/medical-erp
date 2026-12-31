package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/** What a sub-stockist's period comes to. {@code openClaims} above 0 keeps it from being settled. */
public record PeriodFigures(LocalDate from, LocalDate to, BigDecimal secondaryValue, BigDecimal commissionPercent,
        BigDecimal commissionAmount, int claimsCount, BigDecimal claimsCredited, int openClaims) {
}
