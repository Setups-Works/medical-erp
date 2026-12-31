package com.setupsworks.marunthagam.modules.taxation.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Shape rules only (no statutory rate): percentage 0 to 100 with 2 decimals, HSN 4/6/8 digits, periods. */
class TaxRulesTest {

    @ParameterizedTest
    @ValueSource(strings = { "0", "0.0", "0.00", "7", "7.5", "7.55", "99.99", "100", "100.0", "100.00" })
    void acceptsPercentagesFromZeroToHundred(String text) {
        BigDecimal p = TaxRules.percent("rate", text);
        assertThat(p.scale()).isEqualTo(2);
        assertThat(p).isBetween(BigDecimal.ZERO, new BigDecimal("100"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "", " ", "-1", "-0.01", "100.01", "101", "1000", "7.555", "7.", ".5", "1e1", "7,5", "abc", " 7", "7 " })
    void rejectsOtherPercentages(String text) {
        assertThatThrownBy(() -> TaxRules.percent("rate", text)).isInstanceOf(MarunthagamException.class)
                .extracting(e -> ((MarunthagamException) e).code()).isEqualTo("TAX_PERCENT_INVALID");
    }

    @Test
    void nullPercentageIsRejectedAndShowIsTwoDecimals() {
        assertThatThrownBy(() -> TaxRules.percent("cess", null)).isInstanceOf(MarunthagamException.class);
        assertThat(TaxRules.show(new BigDecimal("7.5000"))).isEqualTo("7.50");
        assertThat(TaxRules.show(new BigDecimal("0"))).isEqualTo("0.00");
    }

    @ParameterizedTest
    @ValueSource(strings = { "3004", "300490", "30049099", " 3004 " })
    void acceptsFourSixOrEightDigitHsn(String text) {
        assertThat(TaxRules.hsn(text)).isEqualTo(text.trim());
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "300", "30049", "3004909", "300490999", "30A4", "3004.9", "-3004" })
    void rejectsOtherHsn(String text) {
        assertThatThrownBy(() -> TaxRules.hsn(text)).isInstanceOf(MarunthagamException.class)
                .extracting(e -> ((MarunthagamException) e).code()).isEqualTo("TAX_HSN_INVALID");
    }

    @Test
    void endDateMayEqualStartButNotPrecedeIt() {
        LocalDate d = LocalDate.of(2026, 7, 1);
        TaxRules.period(d, null);
        TaxRules.period(d, d);
        TaxRules.period(d, d.plusDays(1));
        assertThatThrownBy(() -> TaxRules.period(d, d.minusDays(1))).isInstanceOf(MarunthagamException.class)
                .extracting(e -> ((MarunthagamException) e).code()).isEqualTo("TAX_PERIOD_INVALID");
    }

    @Test
    void periodsOverlapWhenTheyShareADay() {
        LocalDate a1 = LocalDate.of(2026, 1, 1);
        LocalDate a2 = LocalDate.of(2026, 3, 31);
        assertThat(TaxRules.overlaps(a1, a2, LocalDate.of(2026, 3, 31), null)).isTrue(); // touching day counts
        assertThat(TaxRules.overlaps(a1, a2, LocalDate.of(2026, 4, 1), null)).isFalse();
        assertThat(TaxRules.overlaps(a1, null, LocalDate.of(2020, 1, 1), LocalDate.of(2026, 1, 1))).isTrue();
        assertThat(TaxRules.overlaps(a1, null, LocalDate.of(2020, 1, 1), LocalDate.of(2025, 12, 31))).isFalse();
        assertThat(TaxRules.overlaps(a1, null, LocalDate.of(2030, 1, 1), null)).isTrue(); // two open-ended rows
    }

    @Test
    void periodCoversItsFirstAndLastDay() {
        LocalDate from = LocalDate.of(2026, 1, 1);
        LocalDate to = LocalDate.of(2026, 3, 31);
        assertThat(TaxRules.covers(from, to, from)).isTrue();
        assertThat(TaxRules.covers(from, to, to)).isTrue();
        assertThat(TaxRules.covers(from, to, from.minusDays(1))).isFalse();
        assertThat(TaxRules.covers(from, to, to.plusDays(1))).isFalse();
        assertThat(TaxRules.covers(from, null, LocalDate.of(2099, 1, 1))).isTrue();
    }
}
