package com.setupsworks.marunthagam.modules.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.modules.sales.domain.CounterChoices.Candidate;
import com.setupsworks.marunthagam.modules.sales.domain.CounterChoices.Pack;
import com.setupsworks.marunthagam.modules.sales.domain.CounterChoices.Switch;

import org.junit.jupiter.api.Test;

/** Ranking of substitutes (POS-24) and the lower-price switch (POS-23). */
class CounterChoicesTest {

    private static final LocalDate SOON = LocalDate.of(2027, 1, 31);
    private static final LocalDate LATER = LocalDate.of(2028, 1, 31);

    private static BigDecimal n(String v) {
        return new BigDecimal(v);
    }

    private static final List<Candidate<String>> THREE = List.of(new Candidate<>("none", null, null),
            new Candidate<>("margin", LATER, n("30")), new Candidate<>("expiry", SOON, n("10")));

    @Test
    void theWeightsDecideAndStockComesFirst() {
        assertThat(CounterChoices.rank(THREE, 100, 0)).containsExactly("expiry", "margin", "none");
        assertThat(CounterChoices.rank(THREE, 0, 100)).containsExactly("margin", "expiry", "none");
        assertThat(CounterChoices.rank(THREE, 0, 0)).containsExactly("margin", "expiry", "none"); // the order given
    }

    @Test
    void anUnknownMarginCountsAsTheLowestAndOneCandidateIsFine() {
        assertThat(CounterChoices.rank(List.of(new Candidate<>("unknown", LATER, null), new Candidate<>("known", LATER, n("5")),
                new Candidate<>("best", LATER, n("9"))), 50, 50)).containsExactly("best", "unknown", "known");
        assertThat(CounterChoices.rank(List.of(new Candidate<>("only", SOON, null)), 50, 50)).containsExactly("only");
        assertThat(CounterChoices.rank(List.<Candidate<String>>of(), 50, 50)).isEmpty();
    }

    @Test
    void theSameUnitsAreGivenFromTheOtherPack() {
        Pack strip10 = new Pack(n("100"), n("10"), n("50"));
        // 2 strips of 10 at 100 = 200; 15s at 90 hold 6 a tablet: 20 tablets = 120, only as loose units.
        Pack strip15 = new Pack(n("90"), n("15"), n("50"));
        assertThat(CounterChoices.convert(strip10, n("2"), null, strip15, true)).contains(new Switch(null, n("20"), n("80.00")));
        assertThat(CounterChoices.convert(strip10, n("2"), null, strip15, false)).isEmpty();
        assertThat(CounterChoices.convert(strip10, n("3"), null, strip15, false)).contains(new Switch(n("2"), null, n("120.00")));
        assertThat(CounterChoices.convert(strip10, null, n("5"), new Pack(n("60"), n("10"), n("1")), true))
                .contains(new Switch(null, n("5"), n("20.00")));
    }

    @Test
    void nothingIsOfferedWhenItIsNotCheaperTooLittleOrNotComparable() {
        Pack from = new Pack(n("100"), n("10"), n("50"));
        assertThat(CounterChoices.convert(from, n("1"), null, new Pack(n("100"), n("10"), n("50")), true)).isEmpty();
        assertThat(CounterChoices.convert(from, n("2"), null, new Pack(n("50"), n("10"), n("1")), true)).isEmpty();
        assertThat(CounterChoices.convert(from, n("1"), null, new Pack(n("50"), null, n("9")), true)).isEmpty();
        // Neither pack size is recorded: a pack for a pack.
        assertThat(CounterChoices.convert(new Pack(n("100"), null, n("5")), n("1"), null, new Pack(n("50"), null, n("5")), true))
                .contains(new Switch(n("1"), null, n("50.00")));
    }
}
