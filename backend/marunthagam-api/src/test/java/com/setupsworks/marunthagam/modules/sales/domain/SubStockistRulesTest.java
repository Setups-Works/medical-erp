package com.setupsworks.marunthagam.modules.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class SubStockistRulesTest {

    @Test
    void amountAndCommissionRoundToPaise() {
        assertThat(SubStockistRules.amount(new BigDecimal("2.5"), new BigDecimal("10.01"))).isEqualByComparingTo("25.03");
        assertThat(SubStockistRules.commission(new BigDecimal("333.33"), new BigDecimal("2.5"))).isEqualByComparingTo("8.33");
        assertThat(SubStockistRules.commission(new BigDecimal("100"), BigDecimal.ZERO)).isEqualByComparingTo("0");
    }

    @Test
    void percentStaysWithinZeroToHundred() {
        assertThat(SubStockistRules.percent("100")).isEqualByComparingTo("100");
        assertThat(SubStockistRules.percent("0")).isEqualByComparingTo("0");
        assertThat(SubStockistRules.percent("100.5")).isNull();
        assertThat(SubStockistRules.percent("-1")).isNull();
        assertThat(SubStockistRules.percent("abc")).isNull();
    }

    @Test
    void periodsOverlapWhenTheyShareADay() {
        LocalDate first = LocalDate.of(2026, 6, 1);
        LocalDate last = LocalDate.of(2026, 6, 30);
        assertThat(SubStockistRules.overlaps(first, last, last, last.plusDays(5))).isTrue();
        assertThat(SubStockistRules.overlaps(first, last, last.plusDays(1), last.plusDays(5))).isFalse();
    }
}
