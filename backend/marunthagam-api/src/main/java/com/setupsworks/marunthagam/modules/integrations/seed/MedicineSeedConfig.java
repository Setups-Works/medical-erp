package com.setupsworks.marunthagam.modules.integrations.seed;

import java.time.Clock;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Registers the seed loader only when the provider is {@code seed} (CAT-10); otherwise nothing here runs. */
@Configuration(proxyBeanMethods = false)
class MedicineSeedConfig {

    @Bean
    @ConditionalOnProperty(name = "meno.integrations.medicine.provider", havingValue = "seed")
    MedicineSeedLoader medicineSeedLoader(JdbcTemplate jdbc, MedicineSeedProperties properties, Clock clock) {
        return new MedicineSeedLoader(jdbc, properties, clock);
    }
}
