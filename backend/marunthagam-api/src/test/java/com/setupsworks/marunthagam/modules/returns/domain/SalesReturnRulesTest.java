package com.setupsworks.marunthagam.modules.returns.domain;

import static org.assertj.core.api.Assertions.assertThat;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.common.error.MarunthagamException;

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
        assertThat(SearchText.contains("A%_!b")).isEqualTo("%a!%!_!!b%");
    }

    @Test
    void quantityIsAboveZeroBelowOneLakhWithFourDecimals() {
        assertThat(SalesReturnRules.qty("2.5", "qty")).isEqualByComparingTo("2.5").hasScaleOf(4);
        assertThat(SalesReturnRules.qty("99999.9999", "qty")).isEqualByComparingTo("99999.9999");
        for (String bad : new String[] { null, "", "0", "0.0000", "-1", "1.23456", "100000", "1e3", " 1", "abc" }) {
            assertThatThrownBy(() -> SalesReturnRules.qty(bad, "lines[0].qty")).isInstanceOfSatisfying(
                    MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("RETURNS_SALES_QTY_INVALID"));
        }
    }

    @Test
    void restockMarkDefaultsToPendingAndRejectsUnknownWords() {
        assertThat(SalesReturnRules.restockState(null)).contains(SalesReturnRules.RestockState.PENDING);
        assertThat(SalesReturnRules.restockState(" ")).contains(SalesReturnRules.RestockState.PENDING);
        assertThat(SalesReturnRules.restockState("saleable")).contains(SalesReturnRules.RestockState.SALEABLE);
        assertThat(SalesReturnRules.restockState("NOT_SALEABLE")).contains(SalesReturnRules.RestockState.NOT_SALEABLE);
        assertThat(SalesReturnRules.restockState("MAYBE")).isEmpty();
    }

    @Test
    void taxableIsQuantityTimesRateAndTaxIsProRatedHalfUp() {
        assertThat(SalesReturnRules.taxable(new BigDecimal("2.5000"), new BigDecimal("12.3456")))
                .isEqualTo(new BigDecimal("30.8640"));
        // 1 of 3 sold: 1.0000 x 10.0000 / 3.0000 = 3.33333 -> 3.3333; 2 of 3: 6.66667 -> 6.6667 (half up)
        assertThat(SalesReturnRules.prorate(new BigDecimal("10.0000"), new BigDecimal("1.0000"),
                new BigDecimal("3.0000"))).isEqualTo(new BigDecimal("3.3333"));
        assertThat(SalesReturnRules.prorate(new BigDecimal("10.0000"), new BigDecimal("2.0000"),
                new BigDecimal("3.0000"))).isEqualTo(new BigDecimal("6.6667"));
        // the exact half goes up: 0.0001 x 1 / 2 = 0.00005 -> 0.0001
        assertThat(SalesReturnRules.prorate(new BigDecimal("0.0001"), BigDecimal.ONE, new BigDecimal("2")))
                .isEqualTo(new BigDecimal("0.0001"));
        // the whole sold quantity gives back the sold amount
        assertThat(SalesReturnRules.prorate(new BigDecimal("6.0000"), new BigDecimal("5.0000"),
                new BigDecimal("5.0000"))).isEqualTo(new BigDecimal("6.0000"));
    }

    @Test
    void returnableIsSoldMinusReturnedNeverBelowZero() {
        assertThat(SalesReturnRules.returnable(new BigDecimal("5"), new BigDecimal("1.5"))).isEqualTo(new BigDecimal("3.5000"));
        assertThat(SalesReturnRules.returnable(new BigDecimal("5"), new BigDecimal("5"))).isEqualByComparingTo("0");
        assertThat(SalesReturnRules.returnable(new BigDecimal("5"), new BigDecimal("6"))).isEqualByComparingTo("0");
    }

    @Test
    void cleanTrimsAndCollapsesAndBlankIsNull() {
        assertThat(SalesReturnRules.clean("  a   b ")).isEqualTo("a b");
        assertThat(SalesReturnRules.clean("   ")).isNull();
        assertThat(SalesReturnRules.clean(null)).isNull();
    }
}
