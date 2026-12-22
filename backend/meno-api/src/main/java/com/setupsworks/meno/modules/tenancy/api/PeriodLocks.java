package com.setupsworks.meno.modules.tenancy.api;

import java.time.LocalDate;
import java.util.UUID;

/**
 * The period lock of the books (PLT-23). Services that write to the books ask it before they write: a date inside a locked range of the branch's company is refused
 * (422 PERIOD_LOCKED) and the transaction rolls back. A null branch checks every company of the business (the safe side).
 */
public interface PeriodLocks {

    /** Throws {@code MenoException} (422, PERIOD_LOCKED) when the date falls in a locked range of the branch's company. */
    void requireOpen(UUID tenantId, UUID branchId, LocalDate date);
}
