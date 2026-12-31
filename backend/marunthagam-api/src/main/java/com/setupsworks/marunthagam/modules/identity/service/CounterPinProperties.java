package com.setupsworks.marunthagam.modules.identity.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code meno.identity.pin}: the counter PIN's rules (PLT-10). Values live in application.yml, overridable per deployment. */
@ConfigurationProperties("meno.identity.pin")
public record CounterPinProperties(int minLength, int maxLength, int maxAttempts, Duration lockDuration) {

    public CounterPinProperties {
        if (minLength < 1 || maxLength < minLength || maxAttempts < 1 || lockDuration == null || lockDuration.isNegative() || lockDuration.isZero()) {
            throw new IllegalArgumentException("meno.identity.pin: need 1 <= min-length <= max-length, max-attempts >= 1 and a positive lock-duration");
        }
    }
}
