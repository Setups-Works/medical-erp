package com.setupsworks.meno.modules.returns.service;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.identity.api.UserBranches;
import com.setupsworks.meno.modules.tenancy.api.BranchDirectory;
import com.setupsworks.meno.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** The branches the signed-in person may write a purchase return for. */
@Component
class ReturnBranches {

    private final BranchDirectory branches;
    private final UserBranches userBranches;

    ReturnBranches(BranchDirectory branches, UserBranches userBranches) {
        this.branches = branches;
        this.userBranches = userBranches;
    }

    List<BranchSummary> usable(UUID tenantId) {
        List<BranchSummary> all = branches.branches(tenantId);
        Set<UUID> usable = userBranches.usable(tenantId, TenantContext.userId().orElse(null),
                all.stream().map(BranchSummary::id).toList());
        return all.stream().filter(b -> usable.contains(b.id())).toList();
    }

    /** The wanted branch, or the only one when none was named. */
    UUID choose(UUID tenantId, UUID wanted) {
        List<BranchSummary> usable = usable(tenantId);
        if (wanted != null) {
            return usable.stream().map(BranchSummary::id).filter(wanted::equals).findFirst().orElseThrow(
                    () -> new MenoException(HttpStatus.BAD_REQUEST, "RETURNS_BRANCH_INVALID",
                            "Choose one of the branches you work at.").setProperty("field", "branchId"));
        }
        if (usable.size() == 1) {
            return usable.get(0).id();
        }
        if (usable.isEmpty()) {
            throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_NO_BRANCH",
                    "You are not assigned to a branch yet. Ask the owner to add you to one.");
        }
        throw new MenoException(HttpStatus.BAD_REQUEST, "RETURNS_BRANCH_REQUIRED",
                "Choose the branch the goods are returned from.").setProperty("field", "branchId");
    }
}
