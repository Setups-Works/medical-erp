package com.setupsworks.marunthagam.modules.party.api;

import static com.setupsworks.marunthagam.common.money.Decimals.round;

import java.math.BigDecimal;

/** Credit-limit check, CALCULATIONS.md section 14: outstanding + unposted (held / ordered) + this bill against the limit. */
public final class CreditPolicy {

    private CreditPolicy() {
    }

    public record Result(BigDecimal exposure, boolean withinLimit) {
    }

    public static Result check(BigDecimal outstanding, BigDecimal unposted, BigDecimal bill, BigDecimal limit) {
        BigDecimal exposure = outstanding.add(unposted).add(bill);
        return new Result(round(exposure, 2), exposure.compareTo(limit) <= 0);
    }
}
