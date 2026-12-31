package com.setupsworks.marunthagam.modules.identity.api;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * Which branches a signed-in person works at (user_branch), for modules whose documents belong to a branch. A person
 * whose role covers every branch (role.all_branches, the owner) may use all of them. Read-only, no permission check.
 *
 * <p>NOTE: same job as {@code BranchAccess} on branch feature/1102-purchase-orders (purchase orders), added here under
 * another name so the two branches merge without a clash. Unify after that branch is merged.
 */
public interface UserBranches {

    /** The part of {@code branchIds} (the tenant's branches) that this user may use. */
    Set<UUID> usable(UUID tenantId, UUID userId, Collection<UUID> branchIds);
}
