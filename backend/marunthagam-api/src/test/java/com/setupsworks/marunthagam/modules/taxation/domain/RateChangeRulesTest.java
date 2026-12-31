package com.setupsworks.marunthagam.modules.taxation.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;

/** GST-15 rules without a database. Placeholder rates, not statutory values. */
class RateChangeRulesTest {

    private static final BigDecimal FIVE = new BigDecimal("5.0000");
    private static final BigDecimal ZERO = BigDecimal.ZERO;

    @Test
    void statusOfAnHsn() {
        assertThat(RateChangeRules.status(null, null, false, FIVE, ZERO)).isEqualTo(RateChangeStatus.NEW);
        assertThat(RateChangeRules.status(new BigDecimal("12"), ZERO, false, FIVE, ZERO)).isEqualTo(RateChangeStatus.CHANGE);
        // Same rate at another scale is the same rate; a different cess is a change.
        assertThat(RateChangeRules.status(new BigDecimal("5"), ZERO, false, FIVE, ZERO)).isEqualTo(RateChangeStatus.SAME);
        assertThat(RateChangeRules.status(new BigDecimal("5"), BigDecimal.ONE, false, FIVE, ZERO))
                .isEqualTo(RateChangeStatus.CHANGE);
        // A later row wins over everything.
        assertThat(RateChangeRules.status(null, null, true, FIVE, ZERO)).isEqualTo(RateChangeStatus.LATER_RATE);
        assertThat(RateChangeStatus.CHANGE.applicable()).isTrue();
        assertThat(RateChangeStatus.NEW.applicable()).isTrue();
        assertThat(RateChangeStatus.SAME.applicable()).isFalse();
        assertThat(RateChangeStatus.LATER_RATE.applicable()).isFalse();
    }

    @Test
    void duplicatesAmountsAndToday() {
        assertThat(RateChangeRules.firstDuplicate(List.of("3004", "3003", "3004"))).isEqualTo("3004");
        assertThat(RateChangeRules.firstDuplicate(List.of("3004", "300490"))).isNull();
        assertThat(RateChangeRules.amount(new BigDecimal("25.5"))).isEqualTo("25.5000");
        assertThat(RateChangeRules.amount(null)).isEqualTo("0.0000");
        // 20:00 UTC is already the next day in India.
        Clock late = Clock.fixed(Instant.parse("2026-12-04T20:00:00Z"), ZoneOffset.UTC);
        assertThat(RateChangeRules.today(late)).isEqualTo(LocalDate.of(2026, 12, 5));
    }
}
