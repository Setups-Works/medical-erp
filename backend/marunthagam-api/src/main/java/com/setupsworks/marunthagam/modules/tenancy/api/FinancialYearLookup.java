package com.setupsworks.marunthagam.modules.tenancy.api;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * Finds the financial year a document belongs to, for modules that number their documents (a document is numbered per
 * branch, document type and financial year, see {@link NumberSeriesFacade}). Read-only, current tenant only (RLS), no
 * permission check: the calling page owns that.
 */
public interface FinancialYearLookup {

    /**
     * The financial year of the branch's company that contains {@code date}; empty when the branch is unknown (or
     * another tenant's) or no year covers the date. A closed year is still returned: blocking it is not decided yet.
     */
    Optional<FinancialYearRef> forBranchOn(UUID branchId, LocalDate date);

    /** The latest start on or before the day of any company's year; a default report period follows it. */
    Optional<LocalDate> latestStart(UUID tenantId, LocalDate day);

    record FinancialYearRef(UUID id, LocalDate startDate, LocalDate endDate) {
    }
}
