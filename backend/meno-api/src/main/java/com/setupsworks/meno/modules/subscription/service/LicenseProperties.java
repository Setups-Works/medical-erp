package com.setupsworks.meno.modules.subscription.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * License activation limits (LIC-03: 5 tries in 15 minutes). Configuration, not constants (rule 13); the hashing
 * pepper is read by {@code LicenseKeyHasher} so it never sits in a record that could be printed.
 */
@ConfigurationProperties("meno.subscription.license")
public record LicenseProperties(@DefaultValue("5") int maxAttempts, @DefaultValue("15") int windowMinutes,
        @DefaultValue("false") boolean renewalEnabled) {
}
