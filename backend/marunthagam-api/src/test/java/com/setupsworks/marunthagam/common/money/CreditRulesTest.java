package com.setupsworks.marunthagam.common.money;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.common.money.CreditRules.Status;

import org.junit.jupiter.api.Test;

/** Credit status, utilisation and available credit (PTY-07): boundaries are exact and no float is involved. */
class CreditRulesTest {

    private static final BigDecimal NEAR = new BigDecimal("80");

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    @Test
    void noLimitIsNoLimitWhateverIsOwed() {
        assertThat(CreditRules.status(null, d("500"), d("100"), NEAR)).isEqualTo(Status.NO_LIMIT);
        assertThat(CreditRules.utilisationPct(null, d("500"))).isNull();
        assertThat(CreditRules.available(null, d("500"))).isNull();
    }

    @Test
    void thresholdsAreExactAtTheBoundaries() {
        BigDecimal limit = d("1000");
        assertThat(CreditRules.status(limit, d("0"), d("0"), NEAR)).isEqualTo(Status.OK);
        assertThat(CreditRules.status(limit, d("799.9999"), d("0"), NEAR)).isEqualTo(Status.OK);
        assertThat(CreditRules.status(limit, d("800"), d("0"), NEAR)).isEqualTo(Status.NEAR_LIMIT);
        assertThat(CreditRules.status(limit, d("1000"), d("0"), NEAR)).isEqualTo(Status.NEAR_LIMIT);
        assertThat(CreditRules.status(limit, d("1000.0001"), d("0"), NEAR)).isEqualTo(Status.OVER_LIMIT);
    }

    @Test
    void overLimitBeatsOverdueAndOverdueBeatsNearLimit() {
        assertThat(CreditRules.status(d("1000"), d("1200"), d("50"), NEAR)).isEqualTo(Status.OVER_LIMIT);
        assertThat(CreditRules.status(d("1000"), d("900"), d("50"), NEAR)).isEqualTo(Status.OVERDUE);
        assertThat(CreditRules.status(d("1000"), d("100"), d("50"), NEAR)).isEqualTo(Status.OVERDUE);
    }

    @Test
    void aZeroLimitMeansNoCredit() {
        assertThat(CreditRules.status(d("0"), d("0"), d("0"), NEAR)).isEqualTo(Status.OK);
        assertThat(CreditRules.status(d("0"), d("0.0001"), d("0"), NEAR)).isEqualTo(Status.OVER_LIMIT);
        assertThat(CreditRules.utilisationPct(d("0"), d("10"))).isNull();
        assertThat(CreditRules.sortKey(d("0"), d("10"))).isGreaterThan(CreditRules.sortKey(d("1"), d("1000")));
    }

    @Test
    void utilisationAndAvailableCredit() {
        assertThat(CreditRules.utilisationPct(d("1000"), d("500"))).isEqualByComparingTo("50.00");
        assertThat(CreditRules.utilisationPct(d("3"), d("1"))).isEqualByComparingTo("33.33");
        assertThat(CreditRules.utilisationPct(d("3"), d("2"))).isEqualByComparingTo("66.67");
        assertThat(CreditRules.utilisationPct(d("1000"), d("1200"))).isEqualByComparingTo("120.00");
        assertThat(CreditRules.available(d("1000"), d("1200")).toPlainString()).isEqualTo("-200.0000");
        assertThat(CreditRules.available(d("1000"), d("250.5")).toPlainString()).isEqualTo("749.5000");
    }

    @Test
    void sortPutsTheBiggestUseFirstAndNoLimitLast() {
        assertThat(CreditRules.sortKey(d("1000"), d("850"))).isGreaterThan(CreditRules.sortKey(d("1000"), d("500")));
        assertThat(CreditRules.sortKey(d("1000"), d("0"))).isGreaterThan(CreditRules.sortKey(null, d("99999")));
    }

    @Test
    void effectiveTermsTakeTheOwnValueThenTheGroupsThenNone() {
        // Own set: wins over the group.
        var own = CreditRules.effective(d("500"), 10, d("1000"), 30);
        assertThat(own.limit()).isEqualByComparingTo("500");
        assertThat(own.days()).isEqualTo(10);
        assertThat(own.source()).isEqualTo(CreditRules.Source.OWN);
        // Own not set: the group's apply.
        var group = CreditRules.effective(null, null, d("1000"), 30);
        assertThat(group.limit()).isEqualByComparingTo("1000");
        assertThat(group.days()).isEqualTo(30);
        assertThat(group.limitSource()).isEqualTo(CreditRules.Source.GROUP);
        assertThat(group.source()).isEqualTo(CreditRules.Source.GROUP);
        // Own 0 is set: no credit, and it does not fall back to the group's limit; days 0 likewise.
        var zero = CreditRules.effective(d("0"), 0, d("1000"), 30);
        assertThat(zero.limit()).isEqualByComparingTo("0");
        assertThat(zero.days()).isZero();
        assertThat(zero.source()).isEqualTo(CreditRules.Source.OWN);
        // Neither: none.
        var none = CreditRules.effective(null, null, null, null);
        assertThat(none.limit()).isNull();
        assertThat(none.days()).isNull();
        assertThat(none.source()).isEqualTo(CreditRules.Source.NONE);
        // Each value on its own: own limit with the group's days.
        var mixed = CreditRules.effective(d("500"), null, null, 45);
        assertThat(mixed.limitSource()).isEqualTo(CreditRules.Source.OWN);
        assertThat(mixed.daysSource()).isEqualTo(CreditRules.Source.GROUP);
        assertThat(mixed.days()).isEqualTo(45);
        assertThat(mixed.source()).isEqualTo(CreditRules.Source.GROUP);
    }
}
