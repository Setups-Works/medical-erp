package com.setupsworks.marunthagam.common.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.history.RefillPatternMaths.Purchase;
import com.setupsworks.marunthagam.common.history.RefillPatternMaths.Refill;

import org.junit.jupiter.api.Test;

/** The pure refill-pattern maths (CRM-01). Synthetic medicines only. */
class RefillPatternMathsTest {

    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID C = UUID.fromString("00000000-0000-0000-0000-00000000000c");

    private static Purchase p(UUID item, String name, String date) {
        return new Purchase(item, name, LocalDate.parse(date));
    }

    @Test
    void medianOfGapsOddAndEven() {
        assertThat(RefillPatternMaths.median(List.of(30))).isEqualTo(30);
        assertThat(RefillPatternMaths.median(List.of(10, 40, 30))).isEqualTo(30);
        // Even count: the middle two (28 and 31) average 29.5, a half rounds up.
        assertThat(RefillPatternMaths.median(List.of(31, 90, 28, 5))).isEqualTo(30);
        assertThat(RefillPatternMaths.median(List.of(28, 30))).isEqualTo(29);
        assertThatThrownBy(() -> RefillPatternMaths.median(List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void gapsAreDaysBetweenConsecutiveDates() {
        assertThat(RefillPatternMaths.gaps(List.of(LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-31"),
                LocalDate.parse("2026-03-02")))).containsExactly(30, 30);
    }

    @Test
    void twoPurchasesGiveOneGapAndExpectedNextIsLastPlusMedian() {
        List<Refill> out = RefillPatternMaths.compute(List.of(p(A, "Alpha", "2026-01-01"), p(A, "Alpha", "2026-01-31")), 2, 10);
        assertThat(out).hasSize(1);
        Refill r = out.get(0);
        assertThat(r.purchases()).isEqualTo(2);
        assertThat(r.typicalGapDays()).isEqualTo(30);
        assertThat(r.lastPurchaseDate()).isEqualTo(LocalDate.parse("2026-01-31"));
        assertThat(r.expectedNext()).isEqualTo(LocalDate.parse("2026-03-02"));
    }

    @Test
    void aSinglePurchaseIsLeftOutAndSameDayBillsCountOnce() {
        List<Purchase> in = new ArrayList<>();
        in.add(p(A, "Alpha", "2026-05-01"));
        in.add(p(A, "Alpha", "2026-05-01")); // same day twice: one purchase
        in.add(p(B, "Beta", "2026-05-01"));
        in.add(p(B, "Beta", "2026-06-01"));
        List<Refill> out = RefillPatternMaths.compute(in, 2, 10);
        assertThat(out).extracting(Refill::itemName).containsExactly("Beta");
    }

    @Test
    void minimumBelowTwoStillNeedsTwoAndHigherMinimumIsHonoured() {
        List<Purchase> in = List.of(p(A, "Alpha", "2026-01-01"), p(A, "Alpha", "2026-02-01"),
                p(B, "Beta", "2026-01-01"), p(B, "Beta", "2026-02-01"), p(B, "Beta", "2026-03-01"));
        assertThat(RefillPatternMaths.compute(in, 1, 10)).hasSize(2);
        assertThat(RefillPatternMaths.compute(in, 3, 10)).extracting(Refill::itemName).containsExactly("Beta");
    }

    @Test
    void orderedByPurchasesThenLatestThenNameAndCutAtTop() {
        List<Purchase> in = new ArrayList<>();
        in.add(p(A, "Alpha", "2026-01-01"));
        in.add(p(A, "Alpha", "2026-02-01"));
        in.add(p(B, "Beta", "2026-01-05"));
        in.add(p(B, "Beta", "2026-03-05"));
        in.add(p(C, "Gamma", "2026-01-01"));
        in.add(p(C, "Gamma", "2026-02-01"));
        in.add(p(C, "Gamma", "2026-02-20"));
        List<Refill> out = RefillPatternMaths.compute(in, 2, 10);
        assertThat(out).extracting(Refill::itemName).containsExactly("Gamma", "Beta", "Alpha");
        assertThat(RefillPatternMaths.compute(in, 2, 2)).extracting(Refill::itemName).containsExactly("Gamma", "Beta");
    }

    @Test
    void nameIsTheOneOnTheLatestBillAndInputOrderDoesNotMatter() {
        List<Refill> out = RefillPatternMaths.compute(List.of(p(A, "New name", "2026-04-01"), p(A, "Old name", "2026-01-01"),
                p(A, "Mid name", "2026-02-01")), 2, 10);
        assertThat(out.get(0).itemName()).isEqualTo("New name");
        assertThat(out.get(0).typicalGapDays()).isEqualTo(45); // gaps 31 and 59: median of two = (31 + 59 + 1) / 2
    }
}
