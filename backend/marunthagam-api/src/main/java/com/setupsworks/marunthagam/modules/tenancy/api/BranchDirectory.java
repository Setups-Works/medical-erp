package com.setupsworks.marunthagam.modules.tenancy.api;

import java.util.List;
import java.util.UUID;

/** Read-only branch list for other modules (identity's Team step picks the branches a person works at). */
public interface BranchDirectory {

    /** The tenant's branches, head office first, then in the order they were added. */
    List<BranchSummary> branches(UUID tenantId);

    /** The branches that still take new documents; {@link #branches} also has the switched-off ones, for history. */
    default List<BranchSummary> open(UUID tenantId) {
        return branches(tenantId).stream().filter(BranchSummary::active).toList();
    }

    record BranchSummary(UUID id, String name, String code, boolean headOffice, boolean active) {

        public BranchSummary(UUID id, String name, String code, boolean headOffice) {
            this(id, name, code, headOffice, true);
        }
    }
}
