package com.setupsworks.marunthagam.modules.reporting.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Limits of the Export centre (rule 13: configuration, not code). The business's own limits (days a file is kept, the bulk-export thresholds, whether restricted data needs approval) are tenant settings.
 * Builder's choice, confidence C: a PDF holds at most 2,000 rows (it is for reading, Excel is for analysis); a scheduled file travels in the email so it may be at most 5 MB; a file is at most 5 MB because
 * files are kept in the database for now (files module).
 */
@ConfigurationProperties("meno.reporting.export-centre")
public record ExportCentreProperties(
        @DefaultValue("2000") int maxPdfRows,
        @DefaultValue("5242880") long maxFileBytes,
        @DefaultValue("5242880") long maxEmailBytes,
        @DefaultValue("25") int pageSize,
        @DefaultValue("100") int maxPageSize,
        @DefaultValue("20") int schedulesPerRun,
        @DefaultValue("50") int maxSchedules) {

    public ExportCentreProperties {
        if (maxPdfRows < 1 || maxFileBytes < 1 || maxEmailBytes < 1 || pageSize < 1 || maxPageSize < pageSize || schedulesPerRun < 1 || maxSchedules < 1) {
            throw new IllegalArgumentException("meno.reporting.export-centre: every limit must be positive");
        }
    }
}
