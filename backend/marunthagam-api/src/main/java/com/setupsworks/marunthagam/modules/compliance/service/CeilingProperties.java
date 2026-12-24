package com.setupsworks.marunthagam.modules.compliance.service;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Ceiling price limits that are configuration, not code (VALIDATION_AND_BUSINESS_RULES.md). All are the builder's
 * sanity bounds (Prakalya to confirm), not statutory values: the dearest price accepted, how early a period may start,
 * how far ahead it may start, and the shortest search text.
 */
@ConfigurationProperties("meno.compliance.ceiling")
public record CeilingProperties(@DefaultValue("10000000") BigDecimal maxPrice,
        @DefaultValue("2000-01-01") LocalDate earliestDate, @DefaultValue("366") int maxFutureDays,
        @DefaultValue("2") int searchMinChars) {
}
