package com.setupsworks.marunthagam.modules.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.inventory.dto.request.LowStockView;

import org.junit.jupiter.api.Test;

/** Reorder rules (INV-06): OUT / LOW / OK, the suggested order quantity (CALCULATIONS.md section 17) and the level checks. */
class ReorderRulesTest {

    private static BigDecimal n(String v) {
        return new BigDecimal(v);
    }

    @Test
    void nothingOnHandIsOutWhateverTheMinimum() {
        assertThat(ReorderRules.state(n("0"), n("10"))).isEqualTo(LowStockState.OUT);
        assertThat(ReorderRules.state(n("0"), n("0"))).isEqualTo(LowStockState.OUT);
    }

    @Test
    void atOrBelowTheMinimumButNotZeroIsLow() {
        assertThat(ReorderRules.state(n("0.0001"), n("10"))).isEqualTo(LowStockState.LOW);
        assertThat(ReorderRules.state(n("10"), n("10.0000"))).isEqualTo(LowStockState.LOW); // equal counts as low
    }

    @Test
    void aboveTheMinimumIsOk() {
        assertThat(ReorderRules.state(n("10.0001"), n("10"))).isEqualTo(LowStockState.OK);
        assertThat(ReorderRules.state(n("1"), n("0"))).isEqualTo(LowStockState.OK);
    }

    @Test
    void suggestedQuantityTopsUpToTheMaximumAndNeverGoesNegative() {
        assertThat(ReorderRules.suggestedOrderQty(LowStockState.LOW, n("4"), n("50"), n("20")))
                .isEqualByComparingTo("46"); // the maximum wins over the fixed reorder quantity (section 17)
        assertThat(ReorderRules.suggestedOrderQty(LowStockState.OUT, n("0"), n("50"), null)).isEqualByComparingTo("50");
        assertThat(ReorderRules.suggestedOrderQty(LowStockState.LOW, n("60"), n("50"), null))
                .isEqualByComparingTo("0"); // a (rare) stock above the maximum never suggests a negative order
    }

    @Test
    void withoutAMaximumTheFixedReorderQuantityIsUsedElseNothing() {
        assertThat(ReorderRules.suggestedOrderQty(LowStockState.LOW, n("4"), null, n("20"))).isEqualByComparingTo("20");
        assertThat(ReorderRules.suggestedOrderQty(LowStockState.LOW, n("4"), null, null)).isNull();
    }

    @Test
    void aHealthyRowHasNoSuggestion() {
        assertThat(ReorderRules.suggestedOrderQty(LowStockState.OK, n("40"), n("50"), n("20"))).isNull();
    }

    @Test
    void quantityTextIsAPlainNonNegativeDecimal() {
        assertThat(ReorderRules.parseQty("12.5")).contains(n("12.5000"));
        assertThat(ReorderRules.parseQty("0")).contains(n("0.0000"));
        assertThat(ReorderRules.parseQty("12345678901234.1234")).isPresent();
        for (String bad : new String[] { "-1", "+1", "1e3", "1.12345", "123456789012345", "", " 1", "1,5", ".5", "1.", "abc",
                null }) {
            assertThat(ReorderRules.parseQty(bad)).as("'%s'", bad).isEmpty();
        }
    }

    @Test
    void levelChecks() {
        assertThat(ReorderRules.maxFitsMin(n("10"), null)).isTrue();
        assertThat(ReorderRules.maxFitsMin(n("10"), n("10"))).isTrue();
        assertThat(ReorderRules.maxFitsMin(n("10"), n("9.9999"))).isFalse();
        assertThat(ReorderRules.reorderQtyPositive(null)).isTrue();
        assertThat(ReorderRules.reorderQtyPositive(n("0.0001"))).isTrue();
        assertThat(ReorderRules.reorderQtyPositive(n("0"))).isFalse();
    }

    @Test
    void viewsPickTheirStates() {
        assertThat(ReorderRules.shows(LowStockView.LOW, LowStockState.OUT)).isTrue();
        assertThat(ReorderRules.shows(LowStockView.LOW, LowStockState.LOW)).isTrue();
        assertThat(ReorderRules.shows(LowStockView.LOW, LowStockState.OK)).isFalse();
        assertThat(ReorderRules.shows(LowStockView.OUT, LowStockState.OUT)).isTrue();
        assertThat(ReorderRules.shows(LowStockView.OUT, LowStockState.LOW)).isFalse();
        assertThat(ReorderRules.shows(LowStockView.ALL, LowStockState.OK)).isTrue();
    }
}
