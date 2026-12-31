package com.setupsworks.marunthagam.modules.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoiceRules.StatusFilter;

import org.junit.jupiter.api.Test;

class SalesInvoiceRulesTest {

    @Test
    void statusParsesAnyCaseAndNeverAcceptsDraft() {
        assertThat(StatusFilter.parse("posted")).contains(StatusFilter.POSTED);
        assertThat(StatusFilter.parse(" Cancelled ")).contains(StatusFilter.CANCELLED);
        assertThat(StatusFilter.parse("ALL")).contains(StatusFilter.ALL);
        assertThat(StatusFilter.parse("DRAFT")).contains(StatusFilter.DRAFT);
        assertThat(StatusFilter.parse("nonsense")).isEmpty();
        assertThat(StatusFilter.parse(null)).isEmpty();
    }

    @Test
    void searchIsTrimmedCollapsedAndMustHaveTwoCharacters() {
        assertThat(SalesInvoiceRules.normaliseSearch(null)).isNull();
        assertThat(SalesInvoiceRules.normaliseSearch("   ")).isNull();
        assertThat(SalesInvoiceRules.normaliseSearch("  Ravi   Kumar ")).isEqualTo("Ravi Kumar");
        assertThat(SalesInvoiceRules.searchTooShort(null)).isFalse();
        assertThat(SalesInvoiceRules.searchTooShort("a")).isTrue();
        assertThat(SalesInvoiceRules.searchTooShort("ab")).isFalse();
    }

    @Test
    void rangeMustRunForwardAndFitTheLimit() {
        LocalDate d = LocalDate.of(2026, 4, 1);
        assertThat(SalesInvoiceRules.rangeValid(null, null, 366)).isTrue();
        assertThat(SalesInvoiceRules.rangeValid(d, null, 366)).isTrue();
        assertThat(SalesInvoiceRules.rangeValid(null, d, 366)).isTrue();
        assertThat(SalesInvoiceRules.rangeValid(d, d, 1)).isTrue();
        assertThat(SalesInvoiceRules.rangeValid(d, d.minusDays(1), 366)).isFalse();
        // 366 days inclusive: 1 April to 1 April of the next year (365 days later) is 366 days.
        assertThat(SalesInvoiceRules.rangeValid(d, d.plusDays(365), 366)).isTrue();
        assertThat(SalesInvoiceRules.rangeValid(d, d.plusDays(366), 366)).isFalse();
    }
}
