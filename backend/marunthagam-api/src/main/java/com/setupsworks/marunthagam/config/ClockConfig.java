package com.setupsworks.marunthagam.config;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.boot.validation.autoconfigure.ValidationConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * One injectable clock so tests can fix time and FY logic never calls {@code now()} directly. "Today" is India's date
 * (Marunthagam serves Indian pharmacies): the servers run in UTC, where the date changes only at 5:30 in the morning. Instants
 * are the same in every zone, so stored times don't change.
 */
@Configuration(proxyBeanMethods = false)
class ClockConfig {

    static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    @Bean
    Clock clock() {
        return Clock.system(BUSINESS_ZONE);
    }

    /** {@code @PastOrPresent} and the like otherwise ask the server's own zone, and refuse today's date after midnight. */
    @Bean
    ValidationConfigurationCustomizer validationUsesTheBusinessClock(Clock clock) {
        return configuration -> configuration.clockProvider(() -> clock);
    }
}
