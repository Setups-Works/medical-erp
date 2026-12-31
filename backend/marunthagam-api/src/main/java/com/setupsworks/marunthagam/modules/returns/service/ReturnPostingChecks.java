package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;

import org.springframework.stereotype.Component;

/** What posting a purchase return and posting a sales return both need. */
@Component
class ReturnPostingChecks {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    static final String APPROVAL_TYPE = "RETURN";

    private final ReturnBranches branches;
    private final BranchFiscalYear years;
    private final ApprovalGate approvals;
    private final Clock clock;

    ReturnPostingChecks(ReturnBranches branches, BranchFiscalYear years, ApprovalGate approvals, Clock clock) {
        this.branches = branches;
        this.years = years;
        this.approvals = approvals;
        this.clock = clock;
    }

    /** Lets it pass, or stops with 409 while somebody still has to approve it. */
    void approve(UUID id, String docNo, UUID branchId, BigDecimal total, String summary, UUID userId) {
        String line = summary.length() > 200 ? summary.substring(0, 200) : summary;
        if (approvals.check(APPROVAL_TYPE, id, docNo, branchId, total, line, userId).outcome()
                == ApprovalGate.Outcome.PENDING) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RETURNS_APPROVAL_PENDING",
                    "This return is waiting for approval. Post it once it is approved.");
        }
    }

    /** Another branch's return looks as if it does not exist. */
    void requireBranch(UUID tenantId, UUID branchId, MarunthagamException notFound) {
        if (branches.usable(tenantId).stream().map(BranchSummary::id).noneMatch(branchId::equals)) {
            throw notFound;
        }
    }

    static void requireDraft(boolean draft, long found, long version) {
        if (version != found) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (!draft) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RETURNS_NOT_POSTABLE", "Only a draft return can be posted.");
        }
    }

    UUID financialYear(UUID branchId, LocalDate date) {
        return years.on(branchId, date).orElseThrow(() -> new MarunthagamException(ErrorKind.RULE_VIOLATION,
                "RETURNS_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
    }

    LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }
}
