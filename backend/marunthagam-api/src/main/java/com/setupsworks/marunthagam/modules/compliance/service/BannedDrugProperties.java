package com.setupsworks.marunthagam.modules.compliance.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Limits of the banned / recalled drug list that are configuration, not code (rule 13). Builder's choices, Prakalya to
 * confirm: {@code minSearchLength} letters before a search runs, {@code defaultPageSize} and {@code maxPageSize} for the
 * list.
 */
@ConfigurationProperties("meno.compliance.banned")
public record BannedDrugProperties(@DefaultValue("2") int minSearchLength, @DefaultValue("25") int defaultPageSize,
        @DefaultValue("100") int maxPageSize) {

    public BannedDrugProperties {
        if (minSearchLength < 1 || minSearchLength > 10) {
            throw new IllegalArgumentException("meno.compliance.banned.min-search-length must be 1 to 10");
        }
        if (maxPageSize < 1 || maxPageSize > 500 || defaultPageSize < 1 || defaultPageSize > maxPageSize) {
            throw new IllegalArgumentException(
                    "meno.compliance.banned page sizes must satisfy 1 <= default <= max <= 500");
        }
    }
}
