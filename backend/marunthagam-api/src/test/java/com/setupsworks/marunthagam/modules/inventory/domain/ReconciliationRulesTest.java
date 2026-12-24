package com.setupsworks.marunthagam.modules.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

/** Drift detection (INV-12): a batch drifts when its cached balance is not the sum of its ledger. */
class ReconciliationRulesTest {

    @Test
    void equalQuantitiesDoNotDriftWhateverTheScale() {
        assertThat(ReconciliationRules.drifts(new BigDecimal("5"), new BigDecimal("5.0000"))).isFalse();
        assertThat(ReconciliationRules.drifts(BigDecimal.ZERO, new BigDecimal("0.0000"))).isFalse();
    }

    @Test
    void anyDifferenceDriftsEvenOneTenThousandth() {
        assertThat(ReconciliationRules.drifts(new BigDecimal("5.0001"), new BigDecimal("5"))).isTrue();
        assertThat(ReconciliationRules.drifts(BigDecimal.ZERO, new BigDecimal("3"))).isTrue();
    }

    @Test
    void differenceIsBalanceMinusLedger() {
        assertThat(ReconciliationRules.difference(new BigDecimal("12"), new BigDecimal("10"))).isEqualByComparingTo("2");
        assertThat(ReconciliationRules.difference(new BigDecimal("8"), new BigDecimal("10"))).isEqualByComparingTo("-2");
    }

    @Test
    void aRunIsCleanOnlyWithZeroDrift() {
        assertThat(ReconciliationRules.status(0)).isEqualTo("CLEAN");
        assertThat(ReconciliationRules.status(1)).isEqualTo("DRIFT");
    }
}
