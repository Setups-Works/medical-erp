package com.setupsworks.marunthagam.modules.compliance.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Limits of the restricted-medicine alerts list that are configuration, not code (rule 13). Builder's choices, Prakalya
 * to confirm.
 */
@ConfigurationProperties("meno.compliance.alerts")
public record RestrictedAlertProperties(@DefaultValue("2") int minSearchLength, @DefaultValue("25") int defaultPageSize,
        @DefaultValue("100") int maxPageSize) {

    public RestrictedAlertProperties {
        if (minSearchLength < 1 || minSearchLength > 10) {
            throw new IllegalArgumentException("meno.compliance.alerts.min-search-length must be 1 to 10");
        }
        if (maxPageSize < 1 || maxPageSize > 500 || defaultPageSize < 1 || defaultPageSize > maxPageSize) {
            throw new IllegalArgumentException(
                    "meno.compliance.alerts page sizes must satisfy 1 <= default <= max <= 500");
        }
    }
}
