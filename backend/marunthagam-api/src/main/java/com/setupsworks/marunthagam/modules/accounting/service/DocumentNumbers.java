package com.setupsworks.marunthagam.modules.accounting.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;

import org.springframework.stereotype.Component;

/** The branch, financial year and number of a document made in accounting. */
@Component
class DocumentNumbers {

    record Numbered(UUID branchId, UUID yearId, String docNo) {
    }

    private final BranchDirectory branches;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;

    DocumentNumbers(BranchDirectory branches, FinancialYearLookup years, NumberSeriesFacade numbers) {
        this.branches = branches;
        this.years = years;
        this.numbers = numbers;
    }

    /** The branch asked for, or the only one there is; empty when there are several and none was named. */
    Optional<UUID> branch(UUID tenantId, UUID wanted) {
        List<BranchSummary> all = branches.branches(tenantId);
        if (wanted == null) {
            return all.size() == 1 ? Optional.of(all.getFirst().id()) : Optional.empty();
        }
        if (all.stream().noneMatch(b -> b.id().equals(wanted))) {
            throw AccountingErrors.notFound("ACCOUNTING_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        return Optional.of(wanted);
    }

    Numbered next(UUID branchId, String docType, LocalDate day) {
        UUID yearId = years.forBranchOn(branchId, day).orElseThrow(() -> AccountingErrors.refused(
                "ACCOUNTING_NO_FINANCIAL_YEAR",
                "There is no financial year for this date. Ask the owner to set up the books.")).id();
        return new Numbered(branchId, yearId, numbers.next(branchId, docType, yearId, null).number());
    }

    Map<UUID, String> branchNames(UUID tenantId) {
        return branches.branches(tenantId).stream().collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
    }
}
