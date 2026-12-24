package com.setupsworks.marunthagam.common.money;

import static com.setupsworks.marunthagam.common.money.CreditRules.Breach.BILL_AGE;
import static com.setupsworks.marunthagam.common.money.CreditRules.Breach.LIMIT;
import static com.setupsworks.marunthagam.common.money.CreditRules.Breach.OPEN_BILLS;
import static com.setupsworks.marunthagam.common.money.CreditRules.Breach.OVERDUE;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class CreditBreachesTest {

    private static final BigDecimal TEN = BigDecimal.TEN;

    @Test
    void eachRuleIsCheckedOnlyWhenSet() {
        assertThat(CreditRules.breaches(null, TEN, false, TEN, null, 9, null, 900L)).isEmpty();
        assertThat(CreditRules.breaches(TEN, TEN, false, TEN, 2, 1, 30, 30L)).isEmpty();
        assertThat(CreditRules.breaches(TEN, new BigDecimal("10.01"), true, TEN, 2, 2, 30, 31L))
                .containsExactly(LIMIT, OVERDUE, OPEN_BILLS, BILL_AGE);
        assertThat(CreditRules.breaches(null, TEN, true, BigDecimal.ZERO, null, 0, 30, null)).isEmpty();
    }
}
