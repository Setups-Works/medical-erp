package com.setupsworks.marunthagam.modules.notification.api;

import java.util.UUID;

/** What a business has chosen for one alert rule (NTF-05): the stored choice, or the platform default. */
public interface AlertRules {

    /** @param threshold days or hours; null for a rule without a number */
    record Rule(boolean enabled, Integer threshold) {
    }

    /** Unknown code throws {@link IllegalArgumentException} (a programming error). */
    Rule effective(UUID tenantId, String code);
}
