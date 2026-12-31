package com.setupsworks.marunthagam.modules.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheckRules.Expected;
import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheckRules.Outcome;
import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheckRules.Row;
import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheckRules.Scanned;
import org.junit.jupiter.api.Test;

class DispatchCheckRulesTest {

    private static final UUID A = UUID.randomUUID();
    private static final UUID B = UUID.randomUUID();
    private static final UUID C = UUID.randomUUID();

    private static BigDecimal n(String v) {
        return new BigDecimal(v);
    }

    @Test
    void matchShortOverAndUnexpectedAreTold() {
        List<Row> rows = DispatchCheckRules.reconcile(List.of(new Expected(A, n("7")), new Expected(B, n("5")),
                new Expected(C, n("2"))), List.of(new Scanned(A, n("7.000")), new Scanned(B, n("6")),
                new Scanned(UUID.randomUUID(), n("1"))));
        assertThat(rows).extracting(Row::outcome).containsExactly(Outcome.MATCH, Outcome.OVER, Outcome.SHORT,
                Outcome.UNEXPECTED);
        assertThat(DispatchCheckRules.allMatch(rows)).isFalse();
    }

    @Test
    void severalScansOfOneMedicineAddUp() {
        List<Row> rows = DispatchCheckRules.reconcile(List.of(new Expected(A, n("7"))),
                List.of(new Scanned(A, n("3")), new Scanned(A, n("4"))));
        assertThat(rows.get(0).scanned()).isEqualByComparingTo("7");
        assertThat(DispatchCheckRules.allMatch(rows)).isTrue();
    }

    @Test
    void nothingExpectedIsNeverAMatch() {
        assertThat(DispatchCheckRules.allMatch(DispatchCheckRules.reconcile(List.of(), List.of()))).isFalse();
    }
}
