package com.setupsworks.marunthagam.common.branchclone;

import java.time.Instant;
import java.util.UUID;

/**
 * One kind of branch set-up the Clone set-up page (PLT-31) can copy from a branch to another (number series, warehouses, counters, racks, people). A module that owns such rows registers a bean of this interface; the
 * page and the history need no change. {@link #copy} runs in the caller's tenant context and transaction and must never touch the source or overwrite anything in the target.
 */
public interface BranchCloner {

    /** Upper-case code, for example RACKS. */
    String code();

    /** What it copies, in words (Racks and shelves). */
    String label();

    /** A short sentence on what is copied and what is not. */
    String description();

    /** How many of these the branch has. */
    long count(UUID tenantId, UUID branchId);

    /** True when the target may already hold some and the rest is added; false = copy only into a branch that has none. */
    default boolean mergeable() {
        return false;
    }

    /** Copies the source branch's rows to the target and says how many were copied and how many left out (with the reason in {@code note}). */
    Outcome copy(UUID tenantId, UUID source, UUID target, UUID by, Instant now);

    record Outcome(long copied, long skipped, String note) {
    }
}
