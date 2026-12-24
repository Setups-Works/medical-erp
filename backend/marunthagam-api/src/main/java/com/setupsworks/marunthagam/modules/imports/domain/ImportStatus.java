package com.setupsworks.marunthagam.modules.imports.domain;

import java.util.Set;

/**
 * Where an import job is. The path is UPLOADED, VALIDATING, VALIDATED, COMMITTING, COMPLETED; a job can also end FAILED
 * (something broke: run it again) or DISCARDED (the person gave up). The names are stored in
 * {@code import_job.status} (CHECK) and shown by the API.
 */
public enum ImportStatus {
    /** File stored, waiting for a worker to check it. */
    UPLOADED,
    /** A worker is reading the file and checking every row; nothing is written to the masters. */
    VALIDATING,
    /** Checked: the person can review the counts and error rows, then approve. */
    VALIDATED,
    /** Approved: a worker is creating the valid rows in one transaction. */
    COMMITTING,
    /** The valid rows were created; the error rows were skipped. */
    COMPLETED,
    FAILED,
    DISCARDED;

    /** Jobs a worker is (or should be) busy with; the sweeper fails these when they hang. */
    public static final Set<ImportStatus> IN_FLIGHT = Set.of(UPLOADED, VALIDATING, COMMITTING);

    /** A job can be thrown away before it is completed, unless a worker is on it right now. */
    public boolean canDiscard() {
        return this == UPLOADED || this == VALIDATED || this == FAILED;
    }

    /** A new job can be made from the stored file once nothing is running on this one. */
    public boolean canRerun() {
        return this == VALIDATED || this == COMPLETED || this == FAILED || this == DISCARDED;
    }

    public boolean isFinished() {
        return this == COMPLETED || this == FAILED || this == DISCARDED;
    }
}
