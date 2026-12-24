package com.setupsworks.marunthagam.modules.returns.service;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.identity.api.UserBranches;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.security.TenantContext;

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
                    () -> new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_BRANCH_INVALID",
                            "Choose one of the branches you work at.").setProperty("field", "branchId"));
        }
        if (usable.size() == 1) {
            return usable.get(0).id();
        }
        if (usable.isEmpty()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_NO_BRANCH",
                    "You are not assigned to a branch yet. Ask the owner to add you to one.");
        }
        throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_BRANCH_REQUIRED",
                "Choose the branch the goods are returned from.").setProperty("field", "branchId");
    }
}
