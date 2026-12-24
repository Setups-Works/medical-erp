package com.setupsworks.marunthagam.modules.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.setupsworks.marunthagam.modules.inventory.domain.MovementRules.Period;

import org.junit.jupiter.api.Test;

/** Period and type rules of the movement history (INV-02): defaults, ends included, India day edges, closed type list. */
class MovementRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);

    @Test
    void noDatesMeansTheLastNDaysEndingToday() {
        Period p = MovementRules.period(null, null, TODAY, 30);
        assertThat(p.to()).isEqualTo(TODAY);
        assertThat(p.from()).isEqualTo(LocalDate.of(2026, 11, 6));
        assertThat(p.days()).isEqualTo(30);
    }

    @Test
    void oneEndGivenDerivesTheOther() {
        assertThat(MovementRules.period(LocalDate.of(2026, 12, 1), null, TODAY, 30).to()).isEqualTo(TODAY);
        Period p = MovementRules.period(null, LocalDate.of(2026, 10, 31), TODAY, 30);
        assertThat(p.from()).isEqualTo(LocalDate.of(2026, 10, 2));
    }

    @Test
    void bothEndsCountSoOneDayIsOneDay() {
        Period p = new Period(TODAY, TODAY);
        assertThat(p.days()).isEqualTo(1);
        assertThat(p.inverted()).isFalse();
        assertThat(p.tooLong(1)).isFalse();
        assertThat(new Period(TODAY, TODAY.plusDays(1)).tooLong(1)).isTrue();
        assertThat(new Period(TODAY.plusDays(1), TODAY).inverted()).isTrue();
    }

    @Test
    void theLongestPeriodIsAllowedAndOneMoreDayIsNot() {
        Period ok = new Period(TODAY.minusDays(365), TODAY); // 366 days
        assertThat(ok.tooLong(366)).isFalse();
        assertThat(new Period(TODAY.minusDays(366), TODAY).tooLong(366)).isTrue();
    }

    @Test
    void thePeriodRunsFromIndiaMidnightToIndiaMidnight() {
        Period p = new Period(LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 4));
        assertThat(p.start()).isEqualTo(Instant.parse("2026-12-03T18:30:00Z")); // 00:00 IST on the 4th
        assertThat(p.endExclusive()).isEqualTo(Instant.parse("2026-12-04T18:30:00Z")); // 00:00 IST on the 5th
    }

    @Test
    void directionFollowsTheSign() {
        assertThat(MovementRules.isInward(new BigDecimal("0.0001"))).isTrue();
        assertThat(MovementRules.isInward(new BigDecimal("-0.0001"))).isFalse();
    }

    @Test
    void typesAreTheClosedListOfTheLedgerAndMatchExactly() {
        assertThat(MovementType.names()).containsExactly("PURCHASE", "SALE", "SALES_RETURN", "PURCHASE_RETURN",
                "EXPIRY_RETURN", "TRANSFER_OUT", "TRANSFER_IN", "ADJUSTMENT", "OPENING", "COUNT",
                "VOUCHER_IN", "VOUCHER_OUT", "JOURNAL_IN", "JOURNAL_OUT");
        assertThat(MovementType.parse("SALE")).contains(MovementType.SALE);
        assertThat(MovementType.parse("sale")).isEmpty();
        assertThat(MovementType.parse("NOPE")).isEmpty();
        assertThat(MovementType.parse(null)).isEmpty();
    }
}
