package com.setupsworks.marunthagam.modules.catalog.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Limits of the master bulk update (rule 13: configuration, not code). Builder's choices, Prakalya to confirm:
 * a change to more than {@code approvalThreshold} medicines needs a second person; a selection of more than
 * {@code maxRows} medicines is refused; changes are written {@code batchSize} medicines at a time; the preview shows
 * {@code sampleSize} rows; job numbers look like {@code BU-000012} ({@code jobPrefix}, {@code jobDigits}).
 */
@ConfigurationProperties("meno.catalog.bulk-update")
public record BulkUpdateProperties(
        @DefaultValue("50") int approvalThreshold,
        @DefaultValue("5000") int maxRows,
        @DefaultValue("500") int batchSize,
        @DefaultValue("20") int sampleSize,
        @DefaultValue("BU") String jobPrefix,
        @DefaultValue("6") int jobDigits) {

    public BulkUpdateProperties {
        if (approvalThreshold < 0 || maxRows < 1 || batchSize < 1 || sampleSize < 1 || jobDigits < 1 || jobDigits > 12) {
            throw new IllegalArgumentException("meno.catalog.bulk-update: threshold >= 0 and the other limits positive");
        }
        if (jobPrefix == null || !jobPrefix.matches("[A-Z0-9]{1,10}")) {
            throw new IllegalArgumentException("meno.catalog.bulk-update.job-prefix must be 1-10 capital letters or digits");
        }
    }

    /** A change to more medicines than the threshold waits for a second person; up to it applies at once. */
    public boolean approvalRequired(long affected) {
        return affected > approvalThreshold;
    }

    /** {@code BU-000012}. */
    public String jobNumber(long number) {
        return jobPrefix + "-" + String.format("%0" + jobDigits + "d", number);
    }
}
