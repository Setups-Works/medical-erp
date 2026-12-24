package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditHistory;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The change history on Medicine details (/masters/items/[id], CAT-20): who changed which values of one medicine,
 * newest first. Needs {@code catalog.item.view} (the Audit report needs {@code audit.log.view}, so this page does
 * its own check and only ever shows this one medicine's entries).
 */
@Service
public class ItemHistoryService {

    public static final int DEFAULT_SIZE = 20;

    private final ItemStore store;
    private final AuditHistory history;
    private final PermissionChecker permissions;

    ItemHistoryService(ItemStore store, AuditHistory history, PermissionChecker permissions) {
        this.store = store;
        this.history = history;
        this.permissions = permissions;
    }

    /** One change. {@code before} / {@code after} hold only the values that changed (null for a creation). */
    public record ItemHistoryEntry(UUID id, Instant at, String userName, String action, String actionLabel,
            String summary, Map<String, Object> before, Map<String, Object> after) {
    }

    @Transactional(readOnly = true)
    public List<ItemHistoryEntry> history(UUID id, int size) {
        permissions.require(ItemListService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        // 404 for another tenant's medicine too: the lookup is tenant-scoped.
        store.find(tenantId, id, false).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist."));
        return history.recent(AuditEntity.ITEM, id, size).stream().map(e -> new ItemHistoryEntry(e.id(), e.at(),
                e.userName(), e.action(), e.actionLabel(), e.summary(), e.before(), e.after())).toList();
    }
}
