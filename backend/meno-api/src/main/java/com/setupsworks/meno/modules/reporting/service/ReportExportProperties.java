package com.setupsworks.meno.modules.reporting.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Limits of the report exports (rule 13: configuration, not code).
 *
 * <p>Builder's choice, Prakalya to confirm: a file holds at most 50,000 rows; more is refused with 422
 * REPORTING_EXPORT_TOO_LARGE and the person narrows the filters. Rows are read {@code batchSize} at a time, so the
 * server never holds a whole report in memory. Bigger exports become background jobs later (reporting AGENTS.md).
 */
@ConfigurationProperties("meno.reporting.export")
public record ReportExportProperties(
        @DefaultValue("50000") int maxRows,
        @DefaultValue("1000") int batchSize) {

    public ReportExportProperties {
        if (maxRows < 1 || batchSize < 1) {
            throw new IllegalArgumentException("meno.reporting.export: max-rows and batch-size must be positive");
        }
    }
}
