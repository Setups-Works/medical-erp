package com.setupsworks.marunthagam.modules.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import com.setupsworks.marunthagam.modules.sales.domain.SalesTargetRules.Slab;

import org.junit.jupiter.api.Test;

class SalesTargetRulesTest {

    private static final List<Slab> PERCENTS = List.of(slab("80", "1"), slab("100", "2"));

    @Test
    void theHighestSlabReachedPaysOnAllSales() {
        assertThat(pays(IncentiveType.PERCENT_ALL, PERCENTS, "1000", "790")).isEqualTo("0.00");
        assertThat(pays(IncentiveType.PERCENT_ALL, PERCENTS, "1000", "900")).isEqualTo("9.00");
        assertThat(pays(IncentiveType.PERCENT_ALL, PERCENTS, "1000", "1200")).isEqualTo("24.00");
    }

    @Test
    void perSlabPaysEachPercentOnItsOwnSales() {
        // 800 to 1000 at 1% and 1000 to 1200 at 2%
        assertThat(pays(IncentiveType.PERCENT_BAND, PERCENTS, "1000", "1200")).isEqualTo("6.00");
        assertThat(pays(IncentiveType.PERCENT_BAND, PERCENTS, "1000", "800")).isEqualTo("0.00");
    }

    @Test
    void aFixedAmountIsPaidOnceForTheHighestSlab() {
        assertThat(pays(IncentiveType.FIXED, List.of(slab("100", "500"), slab("120", "900")), "1000", "1250")).isEqualTo("900.00");
        assertThat(pays(null, List.of(), "1000", "1250")).isEqualTo("0.00");
    }

    @Test
    void almostReachedIsNotReached() {
        BigDecimal target = new BigDecimal("1000");
        BigDecimal almost = new BigDecimal("999.99");
        assertThat(SalesTargetRules.percent(almost, target)).isEqualByComparingTo("99.99");
        assertThat(SalesTargetRules.reached(almost, target)).isFalse();
        assertThat(pays(IncentiveType.FIXED, List.of(slab("100", "500")), "1000", "999.99")).isEqualTo("0.00");
        assertThat(SalesTargetRules.percent(new BigDecimal("-5"), target)).isEqualByComparingTo("0");
        assertThat(pays(IncentiveType.PERCENT_ALL, PERCENTS, "1000", "-5")).isEqualTo("0.00");
    }

    @Test
    void readsNumbersStrictly() {
        assertThat(SalesTargetRules.amount("1500.50")).isEqualByComparingTo("1500.50");
        for (String bad : new String[] { null, "", "0", "-1", "1.234", "1e3", "12345678901" }) {
            assertThat(SalesTargetRules.amount(bad)).isNull();
        }
        assertThat(SalesTargetRules.validReward(IncentiveType.PERCENT_ALL, new BigDecimal("101"))).isFalse();
        assertThat(SalesTargetRules.validReward(IncentiveType.FIXED, new BigDecimal("101"))).isTrue();
        assertThat(SalesTargetRules.validFrom(new BigDecimal("1000.01"))).isFalse();
    }

    private static Slab slab(String from, String reward) {
        return new Slab(new BigDecimal(from), new BigDecimal(reward));
    }

    private static String pays(IncentiveType type, List<Slab> slabs, String target, String sales) {
        return SalesTargetRules.incentive(type, slabs, new BigDecimal(target), new BigDecimal(sales), new BigDecimal(sales)).toPlainString();
    }
}
