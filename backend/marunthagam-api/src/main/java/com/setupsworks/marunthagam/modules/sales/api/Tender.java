package com.setupsworks.marunthagam.modules.sales.api;

import static com.setupsworks.marunthagam.common.money.Decimals.round;
import static com.setupsworks.marunthagam.common.money.Decimals.sum;

import java.math.BigDecimal;
import java.util.List;

/** Cash tendered at the counter, CALCULATIONS.md section 13. */
public final class Tender {

    private Tender() {
    }

    /** Change to return for the cash tendered; never negative. */
    public static BigDecimal change(List<BigDecimal> tenderedCash, BigDecimal billTotal) {
        return round(BigDecimal.ZERO.max(sum(tenderedCash).subtract(billTotal)), 2);
    }
}
