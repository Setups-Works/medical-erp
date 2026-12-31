package com.setupsworks.marunthagam.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

import jakarta.validation.Validation;
import jakarta.validation.constraints.PastOrPresent;

import org.junit.jupiter.api.Test;

/** After midnight in India the servers' UTC date is still yesterday: today must count as today all the same. */
class ClockConfigTest {

    private record Entry(@PastOrPresent LocalDate date) {
    }

    @Test
    void theClockGivesIndiasDate() {
        assertThat(new ClockConfig().clock().getZone()).isEqualTo(ClockConfig.BUSINESS_ZONE);
    }

    @Test
    void todayInIndiaIsNotTheFutureJustAfterMidnight() {
        // 00:10 on 24 December in India, 18:40 on the 23rd in UTC.
        Clock clock = Clock.fixed(Instant.parse("2026-12-23T18:40:00Z"), ClockConfig.BUSINESS_ZONE);
        var configuration = Validation.byDefaultProvider().configure();
        new ClockConfig().validationUsesTheBusinessClock(clock).customize(configuration);
        try (var factory = configuration.buildValidatorFactory()) {
            var validator = factory.getValidator();
            assertThat(validator.validate(new Entry(LocalDate.of(2026, 12, 24)))).isEmpty();
            assertThat(validator.validate(new Entry(LocalDate.of(2026, 12, 25)))).hasSize(1);
        }
    }
}
