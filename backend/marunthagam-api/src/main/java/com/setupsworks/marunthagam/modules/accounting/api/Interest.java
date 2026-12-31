package com.setupsworks.marunthagam.modules.accounting.api;

import static com.setupsworks.marunthagam.common.money.Decimals.MC;
import static com.setupsworks.marunthagam.common.money.Decimals.div;
import static com.setupsworks.marunthagam.common.money.Decimals.round;

import java.math.BigDecimal;

/** Interest on overdue amounts, CALCULATIONS.md section 15. Rate and day basis (365 or 360) are party settings. */
public final class Interest {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private Interest() {
    }

    /** Simple interest: amount x rate % x days / basis days, 2 dp. */
    public static BigDecimal simple(BigDecimal amount, BigDecimal ratePct, BigDecimal days, BigDecimal basisDays) {
        return round(div(div(amount.multiply(ratePct), HUNDRED).multiply(days), basisDays), 2);
    }

    /** Compound monthly: P x ((1 + r/12)^months - 1), 2 dp. */
    public static BigDecimal compoundMonthly(BigDecimal amount, BigDecimal ratePct, int months) {
        BigDecimal r = div(div(ratePct, HUNDRED), BigDecimal.valueOf(12));
        return round(amount.multiply(r.add(BigDecimal.ONE).pow(months, MC).subtract(BigDecimal.ONE)), 2);
    }
}
