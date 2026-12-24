package com.setupsworks.marunthagam.modules.party.service;

import java.math.BigDecimal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Credit terms bounds that are configuration, not code (rule 13). {@code maxLimit}: the largest credit limit one
 * customer may be given; {@code maxDays}: the longest credit period (MASTER_FIELDS.md: 0 to 365); {@code
 * overrideMaxHours}: how far ahead an override may run. All the builder's choice (Prakalya to confirm).
 */
@ConfigurationProperties("meno.credit")
public record CreditProperties(
        @DefaultValue("999999999.99") BigDecimal maxLimit,
        @DefaultValue("365") int maxDays,
        @DefaultValue("24") int overrideMaxHours) {

    public CreditProperties {
        if (maxLimit == null || maxLimit.signum() <= 0 || maxLimit.compareTo(new BigDecimal("9999999999999")) >= 0) {
            throw new IllegalArgumentException("meno.credit.max-limit must be above 0 and below 10000000000000");
        }
        if (maxDays < 1 || maxDays > 3660) {
            throw new IllegalArgumentException("meno.credit.max-days must be 1 to 3660");
        }
        if (overrideMaxHours < 1 || overrideMaxHours > 720) {
            throw new IllegalArgumentException("meno.credit.override-max-hours must be 1 to 720");
        }
    }
}
