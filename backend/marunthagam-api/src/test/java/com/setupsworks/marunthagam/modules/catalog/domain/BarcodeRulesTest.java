package com.setupsworks.marunthagam.modules.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** The barcode shape and GS1 check-digit rules (CAT-04). Published example codes only. */
class BarcodeRulesTest {

    @Test
    void readsTheKindFromTheCode() {
        assertThat(BarcodeRules.parse("4006381333931")).isEqualTo(new BarcodeRules.Parsed("4006381333931", "EAN13"));
        assertThat(BarcodeRules.parse(" 96385074 ").kind()).isEqualTo("EAN8");
        assertThat(BarcodeRules.parse("036000291452").kind()).isEqualTo("UPCA");
        assertThat(BarcodeRules.parse("10012345678902").kind()).isEqualTo("GTIN14");
        // The in-store range (2…) is the pharmacy's own label.
        assertThat(BarcodeRules.parse(BarcodeRules.internalCode(7)).kind()).isEqualTo("INTERNAL");
        // Anything else is a supplier's own code: digits of another length, or letters.
        assertThat(BarcodeRules.parse("1234567890").kind()).isEqualTo("OTHER");
        assertThat(BarcodeRules.parse("SUP-001/A").kind()).isEqualTo("OTHER");
    }

    @Test
    void refusesAWrongCheckDigitOrShape() {
        assertThatThrownBy(() -> BarcodeRules.parse("4006381333932")).isInstanceOf(BarcodeRules.Invalid.class)
                .hasMessage(BarcodeRules.CHECK_DIGIT_MESSAGE);
        assertThatThrownBy(() -> BarcodeRules.parse("96385075")).hasMessage(BarcodeRules.CHECK_DIGIT_MESSAGE);
        assertThatThrownBy(() -> BarcodeRules.parse("  ")).hasMessage(BarcodeRules.REQUIRED_MESSAGE);
        assertThatThrownBy(() -> BarcodeRules.parse(null)).hasMessage(BarcodeRules.REQUIRED_MESSAGE);
        assertThatThrownBy(() -> BarcodeRules.parse("ab")).hasMessage(BarcodeRules.CODE_MESSAGE);
        assertThatThrownBy(() -> BarcodeRules.parse("has space")).hasMessage(BarcodeRules.CODE_MESSAGE);
        assertThatThrownBy(() -> BarcodeRules.parse("x".repeat(49))).hasMessage(BarcodeRules.CODE_MESSAGE);
    }

    @Test
    void ownLabelCodesAreValidEan13StartingWithTwo() {
        for (long n : new long[] { 1, 42, 99_999_999_999L }) {
            String code = BarcodeRules.internalCode(n);
            assertThat(code).hasSize(13).startsWith("2");
            assertThat(BarcodeRules.checkDigitOk(code)).isTrue();
        }
        assertThat(BarcodeRules.internalCode(1)).isEqualTo("2000000000015");
        assertThatThrownBy(() -> BarcodeRules.internalCode(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> BarcodeRules.internalCode(100_000_000_000L)).isInstanceOf(IllegalArgumentException.class);
    }
}
