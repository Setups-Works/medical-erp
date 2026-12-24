package com.setupsworks.marunthagam.modules.tenancy.api;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * The financial year a branch's document of a given date belongs to (documents are numbered per branch, document
 * type and financial year, see {@link NumberSeriesFacade}). Read-only, current tenant only (RLS), no permission check:
 * the calling page owns that.
 *
 * <p>NOTE: same job as {@code FinancialYearLookup} on branch feature/1102-purchase-orders (purchase orders), added
 * here under another name so the two branches merge without a clash. Unify after that branch is merged.
 */
public interface BranchFiscalYear {

    /**
     * The year of the branch's company that contains {@code date}; empty when the branch is unknown (or another
     * tenant's) or no year covers the date. A closed year is still returned: blocking it is not decided yet.
     */
    Optional<YearRef> on(UUID branchId, LocalDate date);

    record YearRef(UUID id, LocalDate startDate, LocalDate endDate) {
    }
}
