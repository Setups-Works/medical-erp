package com.setupsworks.marunthagam.modules.party.service;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.party.repository.PartyMergeStore;
import com.setupsworks.marunthagam.modules.party.repository.SupplierQueries;
import com.setupsworks.marunthagam.modules.party.service.SupplierListService.SupplierSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Supplier details (/masters/suppliers/[id], PTY-01): the profile of one supplier. Read-only; needs
 * {@code party.supplier.view}. A customer, a doctor, an unknown id and another tenant's id all answer the same 404.
 */
@Service
public class SupplierDetailService {

    private final SupplierQueries queries;
    private final TenantFacade tenants;
    private final PermissionChecker permissions;
    private final PartyProfile profile;
    private final PartyMergeStore merges;

    SupplierDetailService(SupplierQueries queries, TenantFacade tenants, PermissionChecker permissions,
            PartyProfile profile, PartyMergeStore merges) {
        this.queries = queries;
        this.tenants = tenants;
        this.permissions = permissions;
        this.profile = profile;
        this.merges = merges;
    }

    /** Everything the list shows plus the state's name and when the supplier was created. */
    public record SupplierDetail(UUID id, String code, String name, String printName, String gstin,
            String stateCode, String stateName, String phone, Integer creditDays, boolean active,
            Instant createdAt, Instant updatedAt, long version, PartyProfile.Parts profile,
            UUID mergedIntoId, String mergedIntoName) {
    }

    @Transactional(readOnly = true)
    public SupplierDetail get(UUID id) {
        permissions.require(SupplierListService.VIEW);
        SupplierQueries.Detail d = queries.findById(TenantContext.requireTenantId(), id)
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND",
                        "This supplier doesn't exist."));
        SupplierQueries.Row r = d.row();
        String stateName = r.stateCode() == null ? null : tenants.stateName(r.stateCode()).orElse(null);
        PartyMergeStore.MergedInto merged = merges.mergedInto(TenantContext.requireTenantId(), r.id()).orElse(null);
        return new SupplierDetail(r.id(), r.code(), r.name(), r.printName(), r.gstin(), r.stateCode(), stateName,
                r.phone(), r.creditDays(), r.active(), d.createdAt(), r.updatedAt(), r.version(),
                profile.load(TenantContext.requireTenantId(), r.id()),
                merged == null ? null : merged.id(), merged == null ? null : merged.name());
    }
}
