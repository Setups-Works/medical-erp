package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.repository.StorageConditionStore;
import com.setupsworks.marunthagam.modules.catalog.repository.StorageConditionStore.Values;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Storage conditions (/masters/categories, CAT-06): a name, an optional temperature range in °C and whether it is a
 * cold-chain condition. Needs {@code catalog.item.manage}. Made inactive, never deleted; audited; optimistic updates.
 * What the cold-chain flag triggers at goods receipt comes with the purchase module.
 */
@Service
public class StorageConditionService {

    private final StorageConditionStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    StorageConditionService(StorageConditionStore store, PermissionChecker permissions, AuditRecorder audit,
            Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record StorageCondition(UUID id, String name, BigDecimal minTempC, BigDecimal maxTempC, boolean coldChain,
            boolean active, Instant updatedAt, long version) {
    }

    /** The whole set of values (create and PUT). */
    public record StorageChange(String name, BigDecimal minTempC, BigDecimal maxTempC, boolean coldChain,
            boolean active, long version) {
    }

    @Transactional(readOnly = true)
    public List<StorageCondition> list(Boolean active) {
        permissions.require(ItemEditService.MANAGE);
        return store.list(TenantContext.requireTenantId(), active).stream().map(StorageConditionService::view)
                .toList();
    }

    @Transactional
    public StorageCondition create(StorageChange c) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Values v = checked(c);
        if (store.nameTaken(tenantId, v.name(), null)) {
            throw nameTaken();
        }
        UUID id;
        try {
            id = store.insert(tenantId, v, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw nameTaken();
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STORAGE_CONDITION, id,
                "Added storage condition " + v.name()).after(auditValues(v)));
        return view(store.find(tenantId, id, false).orElseThrow(StorageConditionService::notFound));
    }

    @Transactional
    public StorageCondition update(UUID id, StorageChange c) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        StorageConditionStore.Row current = store.find(tenantId, id, true)
                .orElseThrow(StorageConditionService::notFound);
        if (current.version() != c.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Values next = checked(c);
        Map<String, Object> before = auditValues(current.values());
        Map<String, Object> after = auditValues(next);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return view(current); // nothing changed: no new version, no audit entry
        }
        if (!current.values().name().equalsIgnoreCase(next.name()) && store.nameTaken(tenantId, next.name(), id)) {
            throw nameTaken();
        }
        try {
            store.update(tenantId, id, next, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw nameTaken();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.STORAGE_CONDITION, id,
                "Changed storage condition " + next.name()).before(before).after(after));
        return view(store.find(tenantId, id, false).orElseThrow(StorageConditionService::notFound));
    }

    private static Values checked(StorageChange c) {
        if (c.minTempC() != null && c.maxTempC() != null && c.minTempC().compareTo(c.maxTempC()) > 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_STORAGE_RANGE_INVALID",
                    "The lowest temperature can't be above the highest.");
        }
        return new Values(c.name(), c.minTempC(), c.maxTempC(), c.coldChain(), c.active());
    }

    private static Map<String, Object> auditValues(Values v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", v.name());
        m.put("minTempC", plain(v.minTempC()));
        m.put("maxTempC", plain(v.maxTempC()));
        m.put("coldChain", v.coldChain());
        m.put("active", v.active());
        return m;
    }

    private static String plain(BigDecimal n) {
        return n == null ? null : n.stripTrailingZeros().toPlainString();
    }

    private static StorageCondition view(StorageConditionStore.Row r) {
        Values v = r.values();
        return new StorageCondition(r.id(), v.name(), v.minTempC(), v.maxTempC(), v.coldChain(), v.active(),
                r.updatedAt(), r.version());
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_STORAGE_NOT_FOUND",
                "This storage condition doesn't exist.");
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_STORAGE_NAME_TAKEN",
                "A storage condition with this name already exists.");
    }
}
