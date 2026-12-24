package com.setupsworks.marunthagam.modules.reporting.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/** The small rules of the account statement (PTY-13): the period text, text the PDF fonts can draw, masked recipients. */
class StatementRulesTest {

    @Test
    void periodReadsInPlainWords() {
        assertThat(StatementPdf.period(null, null)).isEqualTo("all dates");
        assertThat(StatementPdf.period(LocalDate.of(2026, 4, 1), LocalDate.of(2026, 6, 30))).isEqualTo("2026-04-01 to 2026-06-30");
        assertThat(StatementPdf.period(LocalDate.of(2026, 4, 1), null)).isEqualTo("2026-04-01 to today");
        assertThat(StatementPdf.period(null, LocalDate.of(2026, 6, 30))).isEqualTo("start to 2026-06-30");
    }

    @Test
    void textTheFontCannotDrawBecomesAQuestionMarkInsteadOfFailingTheStatement() {
        assertThat(StatementPdf.safe("Sri Murugan Medicals")).isEqualTo("Sri Murugan Medicals");
        assertThat(StatementPdf.safe("\u0bae\u0bc1\u0bb0\u0bc1\u0b95\u0ba9\u0bcd")).matches("\\?{7}");
        assertThat(StatementPdf.safe(null)).isEmpty();
    }

    @Test
    void recipientsAreMaskedBeforeTheyAreStored() {
        assertThat(StatementService.maskEmail("beta@example.test")).isEqualTo("b***@example.test");
        assertThat(StatementService.maskEmail("a@x.test")).isEqualTo("***@x.test");
        assertThat(StatementService.maskPhone("9876543210")).isEqualTo("******3210");
    }
}
