package com.setupsworks.marunthagam.modules.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

/** The pure rules of a stock adjustment: quantity shape, direction, what may be increased, no negative balance. */
class AdjustmentRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);

    @Test
    void quantityIsPlainSignedDecimalWithFourDecimals() {
        assertThat(AdjustmentRules.parseQty("-3")).contains(new BigDecimal("-3.0000"));
        assertThat(AdjustmentRules.parseQty("12.5")).hasValueSatisfying(q -> assertThat(q.scale()).isEqualTo(4));
        assertThat(AdjustmentRules.parseQty("0.0001")).contains(new BigDecimal("0.0001"));
        assertThat(AdjustmentRules.parseQty("12345678901234.1234")).isPresent();
        assertThat(AdjustmentRules.parseQty("0")).hasValueSatisfying(q -> assertThat(q.signum()).isZero());
        for (String bad : new String[] { null, "", "+1", "1e3", "1,5", "1.00001", "--1", "1.", ".5", " 1", "123456789012345", "abc" }) {
            assertThat(AdjustmentRules.parseQty(bad)).as(String.valueOf(bad)).isEmpty();
        }
    }

    @Test
    void directionFollowsTheReason() {
        BigDecimal out = new BigDecimal("-1");
        BigDecimal in = new BigDecimal("1");
        assertThat(AdjustmentRules.directionAllows(AdjustmentRules.DIRECTION_DECREASE, out)).isTrue();
        assertThat(AdjustmentRules.directionAllows(AdjustmentRules.DIRECTION_DECREASE, in)).isFalse();
        assertThat(AdjustmentRules.directionAllows(AdjustmentRules.DIRECTION_INCREASE, in)).isTrue();
        assertThat(AdjustmentRules.directionAllows(AdjustmentRules.DIRECTION_INCREASE, out)).isFalse();
        assertThat(AdjustmentRules.directionAllows(AdjustmentRules.DIRECTION_ANY, in)).isTrue();
        assertThat(AdjustmentRules.directionAllows(AdjustmentRules.DIRECTION_ANY, out)).isTrue();
    }

    @Test
    void stockIsOnlyAddedToActiveBatchesInDate() {
        assertThat(AdjustmentRules.increaseAllowed("ACTIVE", TODAY.plusDays(1), TODAY)).isTrue();
        assertThat(AdjustmentRules.increaseAllowed("ACTIVE", TODAY, TODAY)).isTrue(); // the expiry day still counts
        assertThat(AdjustmentRules.increaseAllowed("ACTIVE", TODAY.minusDays(1), TODAY)).isFalse();
        assertThat(AdjustmentRules.increaseAllowed("BLOCKED", TODAY.plusDays(100), TODAY)).isFalse();
        assertThat(AdjustmentRules.increaseAllowed("RECALLED", TODAY.plusDays(100), TODAY)).isFalse();
    }

    @Test
    void aBalanceNeverGoesBelowZero() {
        assertThat(AdjustmentRules.balanceAfter(new BigDecimal("10.0000"), new BigDecimal("-4"))).contains(new BigDecimal("6.0000"));
        assertThat(AdjustmentRules.balanceAfter(new BigDecimal("10"), new BigDecimal("-10"))).contains(new BigDecimal("0.0000"));
        assertThat(AdjustmentRules.balanceAfter(new BigDecimal("10"), new BigDecimal("-10.0001"))).isEmpty();
        assertThat(AdjustmentRules.balanceAfter(BigDecimal.ZERO, new BigDecimal("2.5"))).contains(new BigDecimal("2.5000"));
    }

    @Test
    void tidyAndHash() {
        assertThat(AdjustmentRules.tidy("  a   b \t c ")).isEqualTo("a b c");
        assertThat(AdjustmentRules.tidy(null)).isEmpty();
        String one = AdjustmentRules.requestHash("DAMAGE", "note", List.of("b1:-1.0000"));
        assertThat(one).hasSize(64).isEqualTo(AdjustmentRules.requestHash("DAMAGE", "note", List.of("b1:-1.0000")));
        assertThat(one).isNotEqualTo(AdjustmentRules.requestHash("DAMAGE", "note", List.of("b1:-2.0000")))
                .isNotEqualTo(AdjustmentRules.requestHash("THEFT", "note", List.of("b1:-1.0000")))
                .isNotEqualTo(AdjustmentRules.requestHash("DAMAGE", "other", List.of("b1:-1.0000")));
    }
}
