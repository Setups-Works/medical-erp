package com.setupsworks.marunthagam.modules.taxation.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class TransferTaxTest {

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    @Test
    void igstAcrossStatesAndEqualHalvesWithinOne() {
        assertThat(TransferTax.of(d("4"), d("30"), d("5"), true)).isEqualTo(new TransferTax(d("120.00"), d("0.00"), d("0.00"), d("6.00")));
        assertThat(TransferTax.of(d("4"), d("30"), d("5"), false)).isEqualTo(new TransferTax(d("120.00"), d("3.00"), d("3.00"), d("0.00")));
    }

    @Test
    void roundsHalfUpToThePaisaAndKeepsTheHalvesEqual() {
        // 3 x 33.335 = 100.005 -> 100.01; 2.5% of 100.01 = 2.50025 -> 2.50
        assertThat(TransferTax.of(d("3"), d("33.335"), d("5"), false)).isEqualTo(new TransferTax(d("100.01"), d("2.50"), d("2.50"), d("0.00")));
        assertThat(TransferTax.of(d("1"), d("10"), d("0"), true).igst()).isEqualByComparingTo("0");
    }

    @Test
    void theStateIsTheFirstTwoDigitsOfTheGstin() {
        assertThat(TransferTax.interState("33BBBBB1111B1ZU", "27AAAAA0000A1Z2")).isTrue();
        assertThat(TransferTax.interState("33BBBBB1111B1ZU", "33AAAAA0000A1Z5")).isFalse();
    }
}
