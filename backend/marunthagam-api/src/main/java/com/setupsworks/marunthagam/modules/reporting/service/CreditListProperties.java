package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Credit limit list setting that is configuration, not code (rule 13). {@code nearLimitPct}: from this share of the
 * limit used a customer shows as NEAR_LIMIT (default 80). The builder's choice (Prakalya to confirm).
 */
@ConfigurationProperties("meno.credit")
public record CreditListProperties(@DefaultValue("80") BigDecimal nearLimitPct) {

    public CreditListProperties {
        if (nearLimitPct == null || nearLimitPct.signum() <= 0 || nearLimitPct.compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("meno.credit.near-limit-pct must be above 0 and at most 100");
        }
    }
}
