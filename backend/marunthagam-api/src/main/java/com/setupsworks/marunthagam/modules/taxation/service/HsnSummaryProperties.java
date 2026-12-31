package com.setupsworks.marunthagam.modules.taxation.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * HSN summary limits that are configuration, not code (rule 13). {@code maxDays}: the longest period of invoice dates
 * one report covers, so a request stays quick (the builder's choice, 366; Prakalya to confirm).
 */
@ConfigurationProperties("meno.taxation.hsn-summary")
public record HsnSummaryProperties(@DefaultValue("366") int maxDays) {

    public HsnSummaryProperties {
        if (maxDays < 1 || maxDays > 3660) {
            throw new IllegalArgumentException("meno.taxation.hsn-summary.max-days must be 1 to 3660");
        }
    }
}
