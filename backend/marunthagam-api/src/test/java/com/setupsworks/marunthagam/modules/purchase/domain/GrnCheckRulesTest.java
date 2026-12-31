package com.setupsworks.marunthagam.modules.purchase.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules.Expected;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules.Key;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules.Outcome;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules.Row;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules.Scanned;

import org.junit.jupiter.api.Test;

class GrnCheckRulesTest {

    private static final UUID AMOX = UUID.randomUUID();
    private static final UUID CETRI = UUID.randomUUID();

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    @Test
    void piecesToShelveAreReceivedPlusFreeMinusDamagedAndNeverNegative() {
        assertThat(GrnCheckRules.toShelve(d("10"), d("2"), d("3"))).isEqualByComparingTo("9");
        assertThat(GrnCheckRules.toShelve(d("0"), d("0"), d("0"))).isEqualByComparingTo("0");
        assertThat(GrnCheckRules.toShelve(d("0"), d("0"), d("5"))).isEqualByComparingTo("0");
    }

    @Test
    void theBatchIsComparedWithoutCaseOrSpaces() {
        assertThat(new Key(AMOX, " b-1 ")).isEqualTo(new Key(AMOX, "B-1"));
        assertThat(new Key(AMOX, "B-1")).isNotEqualTo(new Key(CETRI, "B-1"));
    }

    @Test
    void matchShortOverAndUnexpectedPerMedicineAndBatch() {
        List<Row> rows = GrnCheckRules.reconcile(
                List.of(new Expected(new Key(AMOX, "B1"), d("9")), new Expected(new Key(AMOX, "B2"), d("4")),
                        new Expected(new Key(CETRI, "C1"), d("5"))),
                List.of(new Scanned(new Key(AMOX, "b1"), d("5")), new Scanned(new Key(AMOX, "B1"), d("4")),
                        new Scanned(new Key(AMOX, "B2"), d("1")), new Scanned(new Key(CETRI, "C1"), d("6")),
                        new Scanned(new Key(CETRI, "C9"), d("2"))));
        assertThat(rows).extracting(Row::outcome).containsExactly(Outcome.MATCH, Outcome.SHORT, Outcome.OVER,
                Outcome.UNEXPECTED);
        assertThat(rows.get(0).scanned()).isEqualByComparingTo("9");
        assertThat(GrnCheckRules.allMatch(rows)).isFalse();
    }

    @Test
    void aLineWithNothingToShelveIsLeftOutUnlessSomethingWasScannedForIt() {
        Key allDamaged = new Key(AMOX, "D1");
        assertThat(GrnCheckRules.reconcile(List.of(new Expected(allDamaged, d("0"))), List.of())).isEmpty();
        List<Row> scanned = GrnCheckRules.reconcile(List.of(new Expected(allDamaged, d("0"))),
                List.of(new Scanned(allDamaged, d("1"))));
        assertThat(scanned).singleElement().satisfies(r -> assertThat(r.outcome()).isEqualTo(Outcome.OVER));
    }

    @Test
    void allMatchNeedsAtLeastOneRowAndEveryRowMatching() {
        assertThat(GrnCheckRules.allMatch(List.of())).isFalse();
        List<Row> ok = GrnCheckRules.reconcile(List.of(new Expected(new Key(AMOX, "B1"), d("3"))),
                List.of(new Scanned(new Key(AMOX, "B1"), d("3"))));
        assertThat(GrnCheckRules.allMatch(ok)).isTrue();
    }
}
