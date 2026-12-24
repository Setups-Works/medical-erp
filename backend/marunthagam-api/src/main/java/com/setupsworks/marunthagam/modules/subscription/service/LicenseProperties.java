package com.setupsworks.marunthagam.modules.subscription.service;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * License activation limits (LIC-03: 5 tries in 15 minutes). Configuration, not constants (rule 13); the hashing
 * pepper is read by {@code LicenseKeyHasher} so it never sits in a record that could be printed.
 */
@ConfigurationProperties("meno.subscription.license")
public record LicenseProperties(@DefaultValue("5") int maxAttempts, @DefaultValue("15") int windowMinutes,
        @DefaultValue("false") boolean renewalEnabled, @DefaultValue("false") boolean proRataCreditEnabled,
        @DefaultValue({ "30", "15", "7", "1" }) List<Integer> reminderDays) {

    /** A license counts as expiring this many days before its end: the earliest reminder. */
    public int expiringDays() {
        return reminderDays.stream().mapToInt(Integer::intValue).max().orElse(0);
    }
}
