package com.setupsworks.meno.modules.returns.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class SalesReturnRulesTest {

    @Test
    void statusParsesAnyCaseAndRejectsUnknownWords() {
        assertThat(SalesReturnStatus.parse("posted")).contains(SalesReturnStatus.POSTED);
        assertThat(SalesReturnStatus.parse(" Draft ")).contains(SalesReturnStatus.DRAFT);
        assertThat(SalesReturnStatus.parse("CANCELLED")).contains(SalesReturnStatus.CANCELLED);
        assertThat(SalesReturnStatus.parse("DONE")).isEmpty();
        assertThat(SalesReturnStatus.parse(null)).isEmpty();
    }

    @Test
    void searchIsTrimmedCollapsedAndMustHaveTwoCharacters() {
        assertThat(SalesReturnRules.normaliseSearch(null)).isNull();
        assertThat(SalesReturnRules.normaliseSearch("   ")).isNull();
        assertThat(SalesReturnRules.normaliseSearch("  Ravi   Kumar ")).isEqualTo("Ravi Kumar");
        assertThat(SalesReturnRules.searchTooShort(null)).isFalse();
        assertThat(SalesReturnRules.searchTooShort("a")).isTrue();
        assertThat(SalesReturnRules.searchTooShort("ab")).isFalse();
    }

    @Test
    void rangeNeedsFromNotAfterToAndAllowsOneOpenEnd() {
        LocalDate d = LocalDate.of(2026, 12, 3);
        assertThat(SalesReturnRules.rangeValid(null, null)).isTrue();
        assertThat(SalesReturnRules.rangeValid(d, null)).isTrue();
        assertThat(SalesReturnRules.rangeValid(null, d)).isTrue();
        assertThat(SalesReturnRules.rangeValid(d, d)).isTrue();
        assertThat(SalesReturnRules.rangeValid(d, d.minusDays(1))).isFalse();
    }

    @Test
    void blankFiltersMeanNoFilterAndLikeWildcardsAreEscaped() {
        assertThat(SalesReturnRules.blankToNull("  ")).isNull();
        assertThat(SalesReturnRules.blankToNull(" WRONG_ITEM ")).isEqualTo("WRONG_ITEM");
        assertThat(SalesReturnRules.likePattern("A%_\\b")).isEqualTo("%a\\%\\_\\\\b%");
    }
}
