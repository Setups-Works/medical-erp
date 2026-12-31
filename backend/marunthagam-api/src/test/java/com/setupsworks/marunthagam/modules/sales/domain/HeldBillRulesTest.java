package com.setupsworks.marunthagam.modules.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The field rules and the status of a held bill, with no Spring and no database. */
class HeldBillRulesTest {

    @Test
    void textIsTidiedAndBlankMeansNone() {
        assertThat(HeldBillRules.text("  Counter 2   /  lady in red ", 60, "C", "label", "label"))
                .isEqualTo("Counter 2 / lady in red");
        assertThat(HeldBillRules.text("   ", 60, "C", "label", "label")).isNull();
        assertThat(HeldBillRules.text(null, 60, "C", "label", "label")).isNull();
        assertThat(HeldBillRules.text("x".repeat(60), 60, "C", "label", "label")).hasSize(60);
    }

    @Test
    void textTooLongOrWithControlCharactersIsRefusedWithTheField() {
        assertThatThrownBy(() -> HeldBillRules.text("x".repeat(61), 60, "SALES_HELD_LABEL_INVALID", "label", "label"))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("SALES_HELD_LABEL_INVALID");
                    assertThat(e.status().value()).isEqualTo(400);
                    assertThat(e.properties()).containsEntry("field", "label");
                });
        assertThatThrownBy(() -> HeldBillRules.text("a\tb", 60, "SALES_HELD_LABEL_INVALID", "label", "label"))
                .isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> HeldBillRules.text("a\nb", 60, "SALES_HELD_LABEL_INVALID", "label", "label"))
                .isInstanceOf(MarunthagamException.class);
    }

    @Test
    void quantityIsAboveZeroBelowAHundredThousandWithFourDecimals() {
        assertThat(HeldBillRules.qty("10", "lines[0].qty")).isEqualTo(new BigDecimal("10.0000"));
        assertThat(HeldBillRules.qty("0.0001", "q")).isEqualTo(new BigDecimal("0.0001"));
        assertThat(HeldBillRules.qty("99999.9999", "q")).isEqualTo(new BigDecimal("99999.9999"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "0.0000", "-1", "100000", "1.00001", "abc", "", "1,5", " " })
    void badQuantitiesAreRefused(String text) {
        assertThatThrownBy(() -> HeldBillRules.qty(text, "lines[2].qty")).isInstanceOfSatisfying(MarunthagamException.class,
                e -> {
                    assertThat(e.code()).isEqualTo("SALES_HELD_QTY_INVALID");
                    assertThat(e.properties()).containsEntry("field", "lines[2].qty");
                });
    }

    @Test
    void freeQuantityDefaultsToZeroAndMayBeZero() {
        assertThat(HeldBillRules.freeQty(null, "f")).isEqualTo(new BigDecimal("0.0000"));
        assertThat(HeldBillRules.freeQty("0", "f")).isEqualTo(new BigDecimal("0.0000"));
        assertThat(HeldBillRules.freeQty("2", "f")).isEqualTo(new BigDecimal("2.0000"));
        assertThatThrownBy(() -> HeldBillRules.freeQty("-1", "f")).isInstanceOf(MarunthagamException.class);
    }

    @Test
    void moneyAndPercentAreOptionalButBounded() {
        assertThat(HeldBillRules.money(null, "m")).isNull();
        assertThat(HeldBillRules.money("", "m")).isNull();
        assertThat(HeldBillRules.money("12.5", "m")).isEqualTo(new BigDecimal("12.5000"));
        assertThat(HeldBillRules.money("0", "m")).isEqualTo(new BigDecimal("0.0000"));
        assertThatThrownBy(() -> HeldBillRules.money("10000000", "m")).isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> HeldBillRules.money("-0.5", "m")).isInstanceOf(MarunthagamException.class);
        assertThat(HeldBillRules.percent("100", "p")).isEqualTo(new BigDecimal("100.0000"));
        assertThat(HeldBillRules.percent("0", "p")).isEqualTo(new BigDecimal("0.0000"));
        assertThat(HeldBillRules.percent("12.5", "p")).isEqualTo(new BigDecimal("12.5000"));
        assertThatThrownBy(() -> HeldBillRules.percent("100.01", "p")).isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> HeldBillRules.percent("101", "p")).isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> HeldBillRules.percent("-1", "p")).isInstanceOf(MarunthagamException.class);
    }

    @Test
    void plainTextShowsTheNumberAsSentWithoutPadding() {
        assertThat(HeldBillRules.plain(new BigDecimal("12.5000"))).isEqualTo("12.5");
        assertThat(HeldBillRules.plain(new BigDecimal("100.0000"))).isEqualTo("100");
        assertThat(HeldBillRules.plain(new BigDecimal("0.0000"))).isEqualTo("0");
        assertThat(HeldBillRules.plain(new BigDecimal("2.0000E+1"))).isEqualTo("20");
        assertThat(HeldBillRules.plain(null)).isNull();
    }

    @Test
    void onlyAHeldBillCanBeDiscarded() {
        assertThat(HeldBillStatus.HELD.canDiscard()).isTrue();
        assertThat(HeldBillStatus.DISCARDED.canDiscard()).isFalse();
        assertThat(HeldBillStatus.RESUMED.canDiscard()).isFalse();
    }
}
