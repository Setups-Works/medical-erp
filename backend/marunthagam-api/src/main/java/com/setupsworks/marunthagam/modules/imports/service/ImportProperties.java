package com.setupsworks.marunthagam.modules.imports.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Limits and workers of the Import centre (rule 13: configuration, not code).
 *
 * <p>Builder's choice, Prakalya to confirm: 5 MB and 5,000 data rows per file. {@code workers} threads check and
 * commit jobs, at most {@code queueCapacity} more wait; beyond that an upload is refused with 503 IMPORTS_BUSY.
 * A job still UPLOADED / VALIDATING / COMMITTING after {@code staleAfter} (the server was restarted mid-job) is marked
 * FAILED by the sweeper that runs every {@code sweepInterval}.
 */
@ConfigurationProperties("meno.imports")
public record ImportProperties(
        @DefaultValue("5242880") long maxFileBytes,
        @DefaultValue("5000") int maxRows,
        @DefaultValue("2") int workers,
        @DefaultValue("20") int queueCapacity,
        @DefaultValue("PT30M") Duration staleAfter,
        @DefaultValue("PT10M") Duration sweepInterval) {

    public ImportProperties {
        if (maxFileBytes < 1 || maxRows < 1 || workers < 1 || queueCapacity < 0) {
            throw new IllegalArgumentException("meno.imports: max-file-bytes, max-rows and workers must be positive");
        }
        if (staleAfter.isNegative() || staleAfter.isZero() || sweepInterval.isNegative() || sweepInterval.isZero()) {
            throw new IllegalArgumentException("meno.imports: stale-after and sweep-interval must be positive");
        }
    }
}
