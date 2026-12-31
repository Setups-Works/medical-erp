package com.setupsworks.marunthagam.modules.returns.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import org.junit.jupiter.api.Test;

class SalesCreditNoteRulesTest {

    @Test
    void statusParsesAnyCaseAndRejectsUnknownWords() {
        assertThat(SalesCreditNoteStatus.parse("posted")).contains(SalesCreditNoteStatus.POSTED);
        assertThat(SalesCreditNoteStatus.parse(" Draft ")).contains(SalesCreditNoteStatus.DRAFT);
        assertThat(SalesCreditNoteStatus.parse("CANCELLED")).contains(SalesCreditNoteStatus.CANCELLED);
        assertThat(SalesCreditNoteStatus.parse("DONE")).isEmpty();
        assertThat(SalesCreditNoteStatus.parse(null)).isEmpty();
    }

    @Test
    void searchIsTrimmedCollapsedAndMustHaveTwoCharacters() {
        assertThat(SalesCreditNoteRules.normaliseSearch(null)).isNull();
        assertThat(SalesCreditNoteRules.normaliseSearch("   ")).isNull();
        assertThat(SalesCreditNoteRules.normaliseSearch("  Ravi   Kumar ")).isEqualTo("Ravi Kumar");
        assertThat(SalesCreditNoteRules.searchTooShort(null)).isFalse();
        assertThat(SalesCreditNoteRules.searchTooShort("a")).isTrue();
        assertThat(SalesCreditNoteRules.searchTooShort("ab")).isFalse();
    }

    @Test
    void rangeNeedsFromNotAfterToAndAllowsOneOpenEnd() {
        LocalDate d = LocalDate.of(2026, 12, 3);
        assertThat(SalesCreditNoteRules.rangeValid(null, null)).isTrue();
        assertThat(SalesCreditNoteRules.rangeValid(d, null)).isTrue();
        assertThat(SalesCreditNoteRules.rangeValid(null, d)).isTrue();
        assertThat(SalesCreditNoteRules.rangeValid(d, d)).isTrue();
        assertThat(SalesCreditNoteRules.rangeValid(d, d.minusDays(1))).isFalse();
    }

    @Test
    void blankFiltersMeanNoFilterAndLikeWildcardsAreEscaped() {
        assertThat(SalesCreditNoteRules.blankToNull("  ")).isNull();
        assertThat(SalesCreditNoteRules.blankToNull(" REFUND ")).isEqualTo("REFUND");
        assertThat(SearchText.contains("A%_!b")).isEqualTo("%a!%!_!!b%");
    }
}
