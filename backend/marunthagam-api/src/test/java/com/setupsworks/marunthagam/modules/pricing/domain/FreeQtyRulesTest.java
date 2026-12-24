package com.setupsworks.marunthagam.modules.pricing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/** The builder's free-quantity rules (Hub #1126, Prakalya to confirm). */
class FreeQtyRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);

    @Test
    void quantitiesAreAboveZeroBelowOneLakhWithUpToThreeDecimals() {
        assertThat(FreeQtyRules.quantity("10")).isEqualByComparingTo("10");
        assertThat(FreeQtyRules.quantity("0.5")).isEqualByComparingTo("0.5");
        assertThat(FreeQtyRules.quantity(" 99999.999 ")).isEqualByComparingTo("99999.999");
        assertThat(FreeQtyRules.quantity("0")).isNull();
        assertThat(FreeQtyRules.quantity("0.000")).isNull();
        assertThat(FreeQtyRules.quantity("100000")).isNull();
        assertThat(FreeQtyRules.quantity("1.2345")).isNull();
        assertThat(FreeQtyRules.quantity("-1")).isNull();
        assertThat(FreeQtyRules.quantity("01")).isNull();
        assertThat(FreeQtyRules.quantity("")).isNull();
        assertThat(FreeQtyRules.quantity(null)).isNull();
    }

    @Test
    void freeQuantityCountsWholeSlabsOnly() {
        BigDecimal ten = new BigDecimal("10");
        BigDecimal one = BigDecimal.ONE;
        assertThat(FreeQtyRules.freeFor(new BigDecimal("25"), ten, one)).isEqualByComparingTo("2");
        assertThat(FreeQtyRules.freeFor(new BigDecimal("9.999"), ten, one)).isEqualByComparingTo("0");
        assertThat(FreeQtyRules.freeFor(new BigDecimal("30"), ten, one)).isEqualByComparingTo("3");
        assertThat(FreeQtyRules.freeFor(new BigDecimal("40"), new BigDecimal("20"), new BigDecimal("3")))
                .isEqualByComparingTo("6");
        assertThat(FreeQtyRules.freeFor(new BigDecimal("20"), ten, new BigDecimal("0.5"))).isEqualByComparingTo("1");
        assertThat(FreeQtyRules.freeFor(BigDecimal.ZERO, ten, one)).isEqualByComparingTo("0");
        assertThat(FreeQtyRules.freeFor(null, ten, one)).isEqualByComparingTo("0");
    }

    @Test
    void stateFollowsTheSwitchAndTheDates() {
        assertThat(FreeQtyRules.state(false, TODAY, null, TODAY)).isEqualTo(SchemeState.OFF);
        assertThat(FreeQtyRules.state(true, TODAY, null, TODAY)).isEqualTo(SchemeState.CURRENT);
        assertThat(FreeQtyRules.state(true, TODAY.minusDays(9), TODAY, TODAY)).isEqualTo(SchemeState.CURRENT);
        assertThat(FreeQtyRules.state(true, TODAY.plusDays(1), null, TODAY)).isEqualTo(SchemeState.UPCOMING);
        assertThat(FreeQtyRules.state(true, TODAY.minusDays(9), TODAY.minusDays(1), TODAY)).isEqualTo(SchemeState.ENDED);
    }

    @Test
    void datesOverlapIncludingTheEdgesAndOpenEnds() {
        LocalDate d1 = TODAY;
        LocalDate d10 = TODAY.plusDays(10);
        assertThat(FreeQtyRules.datesOverlap(d1, d10, d10, null)).isTrue(); // touching on the last day
        assertThat(FreeQtyRules.datesOverlap(d1, d10, d10.plusDays(1), null)).isFalse();
        assertThat(FreeQtyRules.datesOverlap(d1, null, d10, d10)).isTrue();
        assertThat(FreeQtyRules.datesOverlap(d10, null, d1, d1.plusDays(2))).isFalse();
    }

    @Test
    void usesClashWhenSameOrBoth() {
        assertThat(SchemeUse.SALE.overlaps(SchemeUse.SALE)).isTrue();
        assertThat(SchemeUse.SALE.overlaps(SchemeUse.BOTH)).isTrue();
        assertThat(SchemeUse.BOTH.overlaps(SchemeUse.PURCHASE)).isTrue();
        assertThat(SchemeUse.SALE.overlaps(SchemeUse.PURCHASE)).isFalse();
    }

    @Test
    void quantityTextDropsTrailingZeros() {
        assertThat(FreeQtyRules.text(new BigDecimal("10.000"))).isEqualTo("10");
        assertThat(FreeQtyRules.text(new BigDecimal("0.500"))).isEqualTo("0.5");
        assertThat(FreeQtyRules.text(new BigDecimal("100.000"))).isEqualTo("100");
    }
}
