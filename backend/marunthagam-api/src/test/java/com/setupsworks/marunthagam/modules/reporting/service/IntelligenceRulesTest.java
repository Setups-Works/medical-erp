package com.setupsworks.marunthagam.modules.reporting.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.setupsworks.marunthagam.common.money.CreditRules;
import com.setupsworks.marunthagam.modules.reporting.service.IntelligenceRules.CustomerFlag;
import com.setupsworks.marunthagam.modules.reporting.service.IntelligenceRules.RefillState;

import org.junit.jupiter.api.Test;

/** The flags of the intelligence page (ANX-04, ANX-10). */
class IntelligenceRulesTest {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private static java.util.List<CustomerFlag> flags(int visits, Integer gap, Long since, String recent, String previous, CreditRules.Status credit) {
        return IntelligenceRules.flags(visits, gap, since, new BigDecimal(recent), new BigDecimal(previous), credit, 90, 200, 20);
    }

    @Test
    void oneBuyingFlagAtATimeWithTheCreditFlagBeside() {
        assertThat(flags(5, 30, 91L, "0", "100", null)).containsExactly(CustomerFlag.LAPSED);
        assertThat(flags(5, 30, 61L, "0", "100", null)).containsExactly(CustomerFlag.AT_RISK);
        assertThat(flags(5, 30, 60L, "80", "100", null)).containsExactly(CustomerFlag.DECLINING);
        assertThat(flags(5, 30, 60L, "81", "100", null)).isEmpty();
        // Two visits are not a habit.
        assertThat(flags(2, 5, 60L, "100", "100", null)).isEmpty();
        assertThat(flags(5, 30, 91L, "0", "0", CreditRules.Status.OVER_LIMIT)).containsExactly(CustomerFlag.OVER_LIMIT, CustomerFlag.LAPSED);
        assertThat(flags(0, null, null, "0", "0", CreditRules.Status.NEAR_LIMIT)).containsExactly(CustomerFlag.NEAR_LIMIT);
    }

    @Test
    void changeIsNullWithNothingBefore() {
        assertThat(IntelligenceRules.changePct(HUNDRED, BigDecimal.ZERO)).isNull();
        assertThat(IntelligenceRules.changePct(new BigDecimal("50"), HUNDRED)).isEqualTo("-50");
    }

    @Test
    void refillStates() {
        LocalDate today = LocalDate.of(2026, 12, 23);
        assertThat(IntelligenceRules.refill(today.minusDays(61), 30, today, 20, 200, 7)).isEqualTo(RefillState.STOPPED);
        assertThat(IntelligenceRules.refill(today.minusDays(37), 30, today, 20, 200, 7)).isEqualTo(RefillState.LATE);
        assertThat(IntelligenceRules.refill(today.minusDays(36), 30, today, 20, 200, 7)).isEqualTo(RefillState.DUE);
        assertThat(IntelligenceRules.refill(today.minusDays(23), 30, today, 20, 200, 7)).isEqualTo(RefillState.DUE);
        assertThat(IntelligenceRules.refill(today.minusDays(22), 30, today, 20, 200, 7)).isEqualTo(RefillState.UPCOMING);
    }
}
