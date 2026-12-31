package com.setupsworks.marunthagam.modules.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

/** Expiry and valuation rules (CALCULATIONS.md sections 11 and 18). The window is passed in, never a constant. */
class StockRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);
    private static final int WINDOW = 90;

    @Test
    void expiredWhenTheLastDayHasPassed() {
        assertThat(StockRules.expiryState(TODAY.minusDays(1), TODAY, WINDOW)).isEqualTo(ExpiryState.EXPIRED);
        assertThat(StockRules.daysToExpiry(TODAY.minusDays(1), TODAY)).isEqualTo(-1);
    }

    @Test
    void theExpiryDayItselfIsStillSellableButNearExpiry() {
        assertThat(StockRules.expiryState(TODAY, TODAY, WINDOW)).isEqualTo(ExpiryState.NEAR_EXPIRY);
    }

    @Test
    void nearExpiryIncludesTheLastDayOfTheWindowAndOkStartsAfterIt() {
        assertThat(StockRules.expiryState(TODAY.plusDays(WINDOW), TODAY, WINDOW)).isEqualTo(ExpiryState.NEAR_EXPIRY);
        assertThat(StockRules.expiryState(TODAY.plusDays(WINDOW + 1), TODAY, WINDOW)).isEqualTo(ExpiryState.OK);
    }

    @Test
    void theWindowFollowsTheConfiguredDays() {
        assertThat(StockRules.expiryState(TODAY.plusDays(30), TODAY, 30)).isEqualTo(ExpiryState.NEAR_EXPIRY);
        assertThat(StockRules.expiryState(TODAY.plusDays(31), TODAY, 30)).isEqualTo(ExpiryState.OK);
        assertThat(StockRules.nearExpiryLimit(TODAY, 30)).isEqualTo(LocalDate.of(2027, 1, 3));
    }

    @Test
    void unitCostIsLandedCostElsePurchaseRateElseUnknown() {
        assertThat(StockRules.unitCost(new BigDecimal("9.5"), new BigDecimal("10"))).isEqualByComparingTo("9.5");
        assertThat(StockRules.unitCost(null, new BigDecimal("10"))).isEqualByComparingTo("10");
        assertThat(StockRules.unitCost(null, null)).isNull();
    }

    @Test
    void batchValueIsQtyTimesCostRoundedHalfUpToFourDecimals() {
        assertThat(StockRules.batchValue(new BigDecimal("10"), new BigDecimal("9.0909"))).isEqualByComparingTo("90.9090");
        // 3 x 0.33335 = 1.00005 -> 1.0001 (half up, not banker's)
        assertThat(StockRules.batchValue(new BigDecimal("3"), new BigDecimal("0.33335")).toPlainString())
                .isEqualTo("1.0001");
        assertThat(StockRules.batchValue(BigDecimal.ZERO, new BigDecimal("5"))).isEqualByComparingTo("0");
        assertThat(StockRules.batchValue(new BigDecimal("4"), null)).isNull();
    }

    @Test
    void moneyTextAlwaysHasFourDecimals() {
        assertThat(StockRules.text(new BigDecimal("5"))).isEqualTo("5.0000");
        assertThat(StockRules.text(new BigDecimal("0.00005"))).isEqualTo("0.0001");
    }

    @Test
    void todayIsTheIndianCalendarDay() {
        // 20:00 UTC on 3 Dec is already 4 Dec, 01:30 in India.
        Clock clock = Clock.fixed(Instant.parse("2026-12-03T20:00:00Z"), ZoneOffset.UTC);
        assertThat(StockRules.today(clock)).isEqualTo(LocalDate.of(2026, 12, 4));
    }
}
