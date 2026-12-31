package com.setupsworks.marunthagam.modules.tenancy.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/** The printing rules of a number series, without a database: prefix tidy-up, year label, zero padding, 16 characters. */
class NumberSeriesServiceTest {

    private static final LocalDate FY_START = LocalDate.of(2026, 4, 1);
    private static final LocalDate FY_END = LocalDate.of(2027, 3, 31);

    @Test
    void numberIsPrefixYearAndZeroPaddedSequence() {
        assertThat(NumberSeriesService.format("AM", FY_START, FY_END, 6, 1)).isEqualTo("AM/26-27/000001");
        assertThat(NumberSeriesService.format("INV", FY_START, FY_END, 4, 123)).isEqualTo("INV/26-27/0123");
        assertThat(NumberSeriesService.format("R", FY_START, FY_END, 1, 9)).isEqualTo("R/26-27/9");
    }

    @Test
    void yearTwoDigitsKeepALeadingZero() {
        assertThat(NumberSeriesService.format("X", LocalDate.of(2008, 4, 1), LocalDate.of(2009, 3, 31), 2, 5))
                .isEqualTo("X/08-09/05");
        assertThat(NumberSeriesService.fyLabel(LocalDate.of(2099, 4, 1), LocalDate.of(2100, 3, 31))).isEqualTo("2099-00");
    }

    @Test
    void financialYearLabelShowsFullStartYear() {
        assertThat(NumberSeriesService.fyLabel(FY_START, FY_END)).isEqualTo("2026-27");
    }

    @Test
    void longestAllowedNumberIsSixteenCharacters() {
        // prefix 3 + "/26-27/" 7 + 6 digits = 16: the longest a GST invoice number may be.
        String longest = NumberSeriesService.format("ABC", FY_START, FY_END, 6, 999_999);
        assertThat(longest).hasSize(NumberSeriesService.MAX_LENGTH);
    }

    @Test
    void prefixIsTrimmedAndUpperCased() {
        assertThat(NumberSeriesService.normalisePrefix(" am/ ")).isEqualTo("AM/");
    }
}
