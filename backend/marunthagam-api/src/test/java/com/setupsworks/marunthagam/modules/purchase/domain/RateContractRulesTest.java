package com.setupsworks.marunthagam.modules.purchase.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.purchase.domain.RateContractRules.Terms;

import org.junit.jupiter.api.Test;

class RateContractRulesTest {

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    @Test
    void freeCountsWholeSlabsOnly() {
        assertThat(RateContractRules.freeFor(d("10"), d("1"), d("25"))).isEqualByComparingTo("2");
        assertThat(RateContractRules.freeFor(d("10"), d("1"), d("9"))).isEqualByComparingTo("0");
        assertThat(RateContractRules.freeFor(null, null, d("9"))).isEqualByComparingTo("0");
    }

    @Test
    void flagsEachBrokenTerm() {
        var t = new Terms(d("90"), d("5"), d("10"), d("1"));
        var out = RateContractRules.check(1, t, d("100"), d("2"), d("20"), d("1"));
        assertThat(out).extracting(RateContractRules.Deviation::kind).containsExactly(RateContractRules.RATE_ABOVE,
                RateContractRules.DISCOUNT_BELOW, RateContractRules.FREE_BELOW);
        assertThat(out.get(2).expected()).isEqualTo("2");
    }

    @Test
    void keepingTheDealFlagsNothing() {
        var t = new Terms(d("90"), d("5"), d("10"), d("1"));
        assertThat(RateContractRules.check(1, t, d("90"), d("5"), d("20"), d("2"))).isEmpty();
        assertThat(RateContractRules.check(1, new Terms(null, BigDecimal.ZERO, null, null), d("500"), d("0"), d("1"),
                d("0"))).isEmpty();
    }
}
