package com.setupsworks.marunthagam.modules.catalog.api;

import com.setupsworks.marunthagam.common.export.ReportExporter;

/** The item master as a CSV (the Export centre, ADM-07): the same file, permission, row cap and audit entry as the Items page's download. */
public interface ItemExports {

    /** Writes the active and inactive medicines matching {@code q} (null for all) and returns how many. Needs {@code catalog.item.export}. */
    long export(String q, ReportExporter.Sink sink);
}
