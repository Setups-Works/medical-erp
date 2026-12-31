package com.setupsworks.marunthagam.modules.catalog.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Limits of the Medicine export (rule 13: configuration, not code).
 *
 * <p>Builder's choice, Prakalya to confirm: a file holds at most 50,000 medicines; more is refused with 422
 * CATALOG_EXPORT_TOO_LARGE and the person narrows the filters. The rows are read {@code batchSize} at a time, so the
 * server never holds the whole list in memory.
 */
@ConfigurationProperties("meno.catalog.export")
public record ItemExportProperties(
        @DefaultValue("50000") int maxRows,
        @DefaultValue("1000") int batchSize) {

    public ItemExportProperties {
        if (maxRows < 1 || batchSize < 1) {
            throw new IllegalArgumentException("meno.catalog.export: max-rows and batch-size must be positive");
        }
    }
}
