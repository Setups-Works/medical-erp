package com.setupsworks.marunthagam.modules.compliance.service;

import java.time.LocalDate;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Pharmacist master settings that are configuration, not code (VALIDATION_AND_BUSINESS_RULES.md): how many days ahead
 * a registration is marked "expires soon", the earliest valid-until date and how many years ahead it may be, and the
 * list limits. All are the builder's choices (Prakalya to confirm), none is statutory; the page only marks, it never
 * blocks anything.
 */
@ConfigurationProperties("meno.compliance.pharmacist")
public record PharmacistProperties(@DefaultValue("60") int expiryWarningDays,
        @DefaultValue("1950-01-01") LocalDate earliestValidUntil, @DefaultValue("50") int maxFutureYears,
        @DefaultValue("2") int minSearchLength) {

    public PharmacistProperties {
        if (expiryWarningDays < 1 || expiryWarningDays > 730) {
            throw new IllegalArgumentException("meno.compliance.pharmacist.expiry-warning-days must be 1 to 730");
        }
        if (maxFutureYears < 1 || maxFutureYears > 100) {
            throw new IllegalArgumentException("meno.compliance.pharmacist.max-future-years must be 1 to 100");
        }
        if (minSearchLength < 1 || minSearchLength > 10) {
            throw new IllegalArgumentException("meno.compliance.pharmacist.min-search-length must be 1 to 10");
        }
    }
}
