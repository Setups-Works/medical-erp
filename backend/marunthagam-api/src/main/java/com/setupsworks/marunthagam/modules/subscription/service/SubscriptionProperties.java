package com.setupsworks.marunthagam.modules.subscription.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The self-service trial (PLT-14). Configuration, not constants (rule 13). The length is the builder's choice
 * (competitors offer 7 to 14 days, ONBOARDING.md; no statutory value exists): researched, decided by the AI,
 * confidence C, recorded in RESEARCHED_ANSWERS.md. {@code enabled} false hides the trial; plans are then assigned by
 * Marunthagam staff or a license key only. {@code warnPercent}: a usage bar turns to a warning at this share of its limit.
 */
@ConfigurationProperties("meno.subscription.trial")
public record SubscriptionProperties(@DefaultValue("true") boolean enabled, @DefaultValue("14") int days,
        @DefaultValue("80") int warnPercent) {

    public SubscriptionProperties {
        if (days < 1 || days > 90) {
            throw new IllegalArgumentException("meno.subscription.trial.days must be 1 to 90");
        }
        if (warnPercent < 1 || warnPercent > 100) {
            throw new IllegalArgumentException("meno.subscription.trial.warn-percent must be 1 to 100");
        }
    }
}
