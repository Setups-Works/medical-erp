package com.setupsworks.marunthagam.modules.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/** As-on rules of the valuation (INV-10): the end of the pharmacy day is the cut-off; the future is refused. */
class ValuationRulesTest {

    @Test
    void theCutOffIsTheStartOfTheNextIndianDay() {
        // 2026-12-04 ends at 2026-12-05 00:00 IST = 2026-12-04 18:30 UTC.
        assertThat(ValuationRules.cutoff(LocalDate.of(2026, 12, 4))).isEqualTo(Instant.parse("2026-12-04T18:30:00Z"));
    }

    @Test
    void aMovementJustBeforeIndianMidnightCountsAndJustAfterDoesNot() {
        Instant cutoff = ValuationRules.cutoff(LocalDate.of(2026, 12, 4));
        assertThat(Instant.parse("2026-12-04T18:29:59Z")).isBefore(cutoff); // 23:59:59 IST on the 4th
        assertThat(Instant.parse("2026-12-04T18:30:00Z")).isEqualTo(cutoff); // 00:00:00 IST on the 5th: excluded (< cutoff)
    }

    @Test
    void onlyADateAfterTodayIsInTheFuture() {
        LocalDate today = LocalDate.of(2026, 12, 4);
        assertThat(ValuationRules.inTheFuture(today, today)).isFalse();
        assertThat(ValuationRules.inTheFuture(today.minusDays(400), today)).isFalse();
        assertThat(ValuationRules.inTheFuture(today.plusDays(1), today)).isTrue();
    }

    @Test
    void theOnlyMethodIsBatchCost() {
        assertThat(ValuationRules.METHOD).isEqualTo("BATCH_COST");
    }
}
