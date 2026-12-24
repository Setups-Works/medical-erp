package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.repository.ColdChainStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The storage report for cold-chain medicines (INV-14): which medicines need a cold-chain storage condition and the
 * temperature range each must be kept in. Read only, so it writes nothing and is not audited. Needs
 * {@code catalog.item.view}. Stock on hand and goods-receipt checks come with the inventory and purchase reports.
 */
@Service
public class ColdChainService {

    static final String VIEW = "catalog.item.view";

    private final ColdChainStore store;
    private final PermissionChecker permissions;

    ColdChainService(ColdChainStore store, PermissionChecker permissions) {
        this.store = store;
        this.permissions = permissions;
    }

    public record ColdChainItem(UUID id, String code, String name, String manufacturerName, String dosageForm,
            UUID storageConditionId, String storageName, BigDecimal minTempC, BigDecimal maxTempC, boolean active) {
    }

    public record ColdChainPage(List<ColdChainItem> items, int page, int size, long total, int totalPages) {
    }

    @Transactional(readOnly = true)
    public ColdChainPage list(String q, UUID storageConditionId, boolean includeInactive, int page, int size) {
        permissions.require(VIEW);
        String term = q == null || q.isBlank() ? null : q.trim();
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        ColdChainStore.Page rows = store.page(TenantContext.requireTenantId(), term, storageConditionId,
                includeInactive, (int) Math.min(offset, Integer.MAX_VALUE), size);
        int totalPages = (int) ((rows.total() + size - 1) / size);
        return new ColdChainPage(rows.rows().stream().map(r -> new ColdChainItem(r.id(), r.code(), r.name(),
                r.manufacturerName(), r.dosageForm(), r.storageConditionId(), r.storageName(), r.minTempC(),
                r.maxTempC(), r.active())).toList(), page, size, rows.total(), totalPages);
    }
}
