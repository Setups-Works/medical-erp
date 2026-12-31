package com.setupsworks.marunthagam.modules.fieldsales.service;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.fieldsales.repository.FieldVisitStore;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.sales.api.FieldSelling;
import com.setupsworks.marunthagam.modules.sales.api.FieldSelling.FieldCustomer;
import com.setupsworks.marunthagam.modules.sales.api.SalesmanLookup;
import com.setupsworks.marunthagam.modules.sales.api.SalesmanLookup.SalesmanRef;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

/**
 * Who the signed-in person is in the field and what they may touch: the salesman linked to the login, that salesman's
 * customers and the person's own branches. The salesman is never taken from a request.
 */
@Component
class FieldAccess {

    static final String VISIT = "fieldsales.visit.manage";
    static final String TEAM = "fieldsales.team.view";
    static final String LOGINS = "fieldsales.team.manage";

    private final PermissionChecker permissions;
    private final FieldVisitStore store;
    private final SalesmanLookup salesmen;
    private final FieldSelling selling;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;

    FieldAccess(PermissionChecker permissions, FieldVisitStore store, SalesmanLookup salesmen, FieldSelling selling,
            BranchDirectory branches, BranchAccess branchAccess) {
        this.permissions = permissions;
        this.store = store;
        this.salesmen = salesmen;
        this.selling = selling;
        this.branches = branches;
        this.branchAccess = branchAccess;
    }

    boolean may(String permission) {
        return permissions.has(permission);
    }

    void require(String permission) {
        permissions.require(permission);
    }

    /** Null when the login isn't linked to an active salesman. */
    SalesmanRef linked() {
        UUID tenantId = TenantContext.requireTenantId();
        return TenantContext.userId().flatMap(u -> store.salesmanOf(tenantId, u)).flatMap(s -> salesmen.find(tenantId, s))
                .filter(SalesmanRef::active).orElse(null);
    }

    /** The salesman of the signed-in person, who must be allowed to work as one. */
    SalesmanRef salesman() {
        require(VISIT);
        SalesmanRef me = linked();
        if (me == null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "FIELD_NOT_LINKED",
                    "Your login isn't linked to a salesman yet. Ask the owner to link it.");
        }
        return me;
    }

    FieldCustomer customer(SalesmanRef me, UUID customerId) {
        return selling.customersOf(TenantContext.requireTenantId(), me.id()).stream().filter(c -> c.id().equals(customerId)).findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "FIELD_CUSTOMER_NOT_FOUND",
                        "This customer isn't on your list. Ask the office to put them there."));
    }

    List<BranchSummary> usableBranches() {
        UUID tenantId = TenantContext.requireTenantId();
        List<BranchSummary> all = branches.branches(tenantId);
        Set<UUID> usable = branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all.stream().map(BranchSummary::id).toList());
        return all.stream().filter(b -> usable.contains(b.id())).toList();
    }

    /** The branch asked for when the person works there, else their only one. */
    UUID branch(UUID wanted) {
        List<BranchSummary> usable = usableBranches();
        if (wanted == null && usable.size() == 1) {
            return usable.getFirst().id();
        }
        return usable.stream().map(BranchSummary::id).filter(id -> id.equals(wanted)).findFirst().orElseThrow(() -> usable.isEmpty()
                ? new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "FIELD_NO_BRANCH",
                        "You are not assigned to a branch yet. Ask the owner to add you to one.")
                : new MarunthagamException(HttpStatus.BAD_REQUEST, "FIELD_BRANCH_REQUIRED", "Choose one of the branches you work at.")
                        .setProperty("field", "branchId"));
    }
}
