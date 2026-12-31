package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.api.WarehouseDirectory;
import com.setupsworks.marunthagam.modules.tenancy.repository.WarehouseSettingStore;
import com.setupsworks.marunthagam.modules.tenancy.repository.WarehouseStore;
import com.setupsworks.marunthagam.modules.tenancy.repository.WarehouseStore.Values;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Warehouses of a branch (MKT-06): code, name and whether it is a cold room. Needs {@code tenancy.warehouse.manage}
 * (looking needs {@code .view}). Made inactive, never deleted; the branch never changes; audited; optimistic updates.
 * Other modules read the list through {@link WarehouseDirectory}.
 */
@Service
public class WarehouseService implements WarehouseDirectory {

    public static final String VIEW = "tenancy.warehouse.view";
    public static final String MANAGE = "tenancy.warehouse.manage";

    private final WarehouseStore store;
    private final WarehouseSettingStore settings;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    WarehouseService(WarehouseStore store, WarehouseSettingStore settings, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.settings = settings;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record Warehouse(UUID id, UUID branchId, String branchName, String code, String name, boolean coldRoom,
            boolean active, Instant updatedAt, long version) {
    }

    /** The whole set of values (create and PUT). The branch is only used by create. */
    public record Change(UUID branchId, String code, String name, boolean coldRoom, boolean active, long version) {
    }

    @Transactional(readOnly = true)
    public List<Warehouse> list(UUID branchId, Boolean active) {
        permissions.require(VIEW);
        return store.list(TenantContext.requireTenantId(), branchId, active).stream().map(WarehouseService::view)
                .toList();
    }

    @Transactional
    public Warehouse create(Change c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (!store.branchExists(tenantId, c.branchId())) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "TENANCY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        Values v = new Values(c.branchId(), c.code(), c.name(), c.coldRoom(), c.active());
        if (store.codeTaken(tenantId, v.branchId(), v.code(), null)) {
            throw codeTaken();
        }
        if (store.nameTaken(tenantId, v.branchId(), v.name(), null)) {
            throw nameTaken();
        }
        UUID id;
        try {
            id = store.insert(tenantId, v, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw nameTaken();
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.WAREHOUSE, id, "Added warehouse " + v.name())
                .after(auditValues(v)));
        return view(store.find(tenantId, id, false).orElseThrow(WarehouseService::notFound));
    }

    @Transactional
    public Warehouse update(UUID id, Change c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        WarehouseStore.Row current = store.find(tenantId, id, true).orElseThrow(WarehouseService::notFound);
        if (current.version() != c.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Values next = new Values(current.values().branchId(), c.code(), c.name(), c.coldRoom(), c.active());
        Map<String, Object> before = auditValues(current.values());
        Map<String, Object> after = auditValues(next);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return view(current); // nothing changed: no new version, no audit entry
        }
        if (!current.values().code().equals(next.code()) && store.codeTaken(tenantId, next.branchId(), next.code(), id)) {
            throw codeTaken();
        }
        if (!current.values().name().equalsIgnoreCase(next.name())
                && store.nameTaken(tenantId, next.branchId(), next.name(), id)) {
            throw nameTaken();
        }
        if (current.values().active() && !next.active() && settings.isBranchDefault(tenantId, id)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_WAREHOUSE_IS_BRANCH_DEFAULT",
                    "This is the branch's default warehouse. Choose another default in Warehouse settings first.");
        }
        try {
            store.update(tenantId, id, next, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw nameTaken();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.WAREHOUSE, id, "Changed warehouse " + next.name())
                .before(before).after(after));
        return view(store.find(tenantId, id, false).orElseThrow(WarehouseService::notFound));
    }

    @Override
    @Transactional(readOnly = true)
    public List<WarehouseSummary> activeWarehouses(UUID tenantId) {
        return store.list(tenantId, null, true).stream().map(WarehouseService::summary).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<WarehouseSummary> find(UUID tenantId, UUID id) {
        return store.find(tenantId, id, false).map(WarehouseService::summary);
    }

    @Override
    @Transactional(readOnly = true)
    public BranchDefaults branchDefaults(UUID tenantId, UUID branchId) {
        return settings.find(tenantId, branchId, false).map(r -> new BranchDefaults(r.defaultInId(), r.defaultOutId()))
                .orElse(new BranchDefaults(null, null));
    }

    private static WarehouseSummary summary(WarehouseStore.Row r) {
        Values v = r.values();
        return new WarehouseSummary(r.id(), v.branchId(), r.branchName(), v.code(), v.name(), v.coldRoom(), v.active());
    }

    private static Map<String, Object> auditValues(Values v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("branchId", v.branchId());
        m.put("code", v.code());
        m.put("name", v.name());
        m.put("coldRoom", v.coldRoom());
        m.put("active", v.active());
        return m;
    }

    private static Warehouse view(WarehouseStore.Row r) {
        Values v = r.values();
        return new Warehouse(r.id(), v.branchId(), r.branchName(), v.code(), v.name(), v.coldRoom(), v.active(),
                r.updatedAt(), r.version());
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "TENANCY_WAREHOUSE_NOT_FOUND", "This warehouse doesn't exist.");
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_WAREHOUSE_NAME_TAKEN",
                "This branch already has a warehouse with this name.");
    }

    private static MarunthagamException codeTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_WAREHOUSE_CODE_TAKEN",
                "This branch already has a warehouse with this code.");
    }
}
