package com.setupsworks.marunthagam.modules.party.service;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.party.repository.PartyMergeStore;
import com.setupsworks.marunthagam.modules.party.repository.CustomerQueries;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer details (/masters/customers/[id], PTY-02): the profile of one retail customer or wholesale retailer.
 * Read-only; needs {@code party.customer.view}. A supplier, a doctor, an unknown id and another tenant's id all
 * answer the same 404.
 */
@Service
public class CustomerDetailService {

    private final CustomerQueries queries;
    private final TenantFacade tenants;
    private final PermissionChecker permissions;
    private final PartyProfile profile;
    private final PartyMergeStore merges;

    CustomerDetailService(CustomerQueries queries, TenantFacade tenants, PermissionChecker permissions,
            PartyProfile profile, PartyMergeStore merges) {
        this.queries = queries;
        this.tenants = tenants;
        this.permissions = permissions;
        this.profile = profile;
        this.merges = merges;
    }

    /** Everything the list shows plus the state's name and when the customer was created. */
    public record CustomerDetail(UUID id, String type, String code, String name, String printName, String gstin,
            String stateCode, String stateName, String phone, Integer creditDays, boolean active,
            Instant createdAt, Instant updatedAt, long version, PartyProfile.Parts profile,
            UUID mergedIntoId, String mergedIntoName) {
    }

    @Transactional(readOnly = true)
    public CustomerDetail get(UUID id) {
        permissions.require(CustomerListService.VIEW);
        CustomerQueries.Detail d = queries.findById(TenantContext.requireTenantId(), id)
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_CUSTOMER_NOT_FOUND",
                        "This customer doesn't exist."));
        CustomerQueries.Row r = d.row();
        String stateName = r.stateCode() == null ? null : tenants.stateName(r.stateCode()).orElse(null);
        PartyMergeStore.MergedInto merged = merges.mergedInto(TenantContext.requireTenantId(), r.id()).orElse(null);
        return new CustomerDetail(r.id(), r.type(), r.code(), r.name(), r.printName(), r.gstin(), r.stateCode(),
                stateName, r.phone(), r.creditDays(), r.active(), d.createdAt(), r.updatedAt(), r.version(),
                profile.load(TenantContext.requireTenantId(), r.id()),
                merged == null ? null : merged.id(), merged == null ? null : merged.name());
    }
}
