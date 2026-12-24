package com.setupsworks.marunthagam.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on {@code @Scheduled} jobs (audit partition upkeep today). Jobs must be safe to run on every instance at
 * once: there is no cluster lock, so each job guards itself (for example with a PostgreSQL advisory lock).
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class SchedulingConfig {
}
