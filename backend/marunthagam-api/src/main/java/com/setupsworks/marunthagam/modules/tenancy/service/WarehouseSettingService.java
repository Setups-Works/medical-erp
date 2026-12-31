package com.setupsworks.marunthagam.modules.tenancy.service;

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
import com.setupsworks.marunthagam.modules.tenancy.repository.WarehouseSettingStore;
import com.setupsworks.marunthagam.modules.tenancy.repository.WarehouseSettingStore.Row;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Warehouse settings (MKT-06): each branch's default receiving and issuing warehouse. Needs
 * {@code tenancy.warehousesetting.manage} (reading too). A default must be an active warehouse of the same branch;
 * clearing it is allowed; audited; optimistic updates (version 0 = the branch has no setting yet).
 */
@Service
public class WarehouseSettingService {

    public static final String MANAGE = "tenancy.warehousesetting.manage";

    private final WarehouseSettingStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    WarehouseSettingService(WarehouseSettingStore store, PermissionChecker permissions, AuditRecorder audit,
            Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record BranchSetting(UUID branchId, String branchName, String branchCode, int activeWarehouses,
            UUID defaultInWarehouseId, UUID defaultOutWarehouseId, Instant updatedAt, long version) {
    }

    public record Change(UUID defaultInWarehouseId, UUID defaultOutWarehouseId, long version) {
    }

    @Transactional(readOnly = true)
    public List<BranchSetting> list() {
        permissions.require(MANAGE);
        return store.list(TenantContext.requireTenantId()).stream().map(WarehouseSettingService::view).toList();
    }

    @Transactional
    public BranchSetting update(UUID branchId, Change c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row current = store.find(tenantId, branchId, true).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "TENANCY_BRANCH_NOT_FOUND", "This branch doesn't exist."));
        if (current.version() != c.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        requireUsable(tenantId, branchId, c.defaultInWarehouseId());
        requireUsable(tenantId, branchId, c.defaultOutWarehouseId());
        Map<String, Object> before = values(current.defaultInId(), current.defaultOutId());
        Map<String, Object> after = values(c.defaultInWarehouseId(), c.defaultOutWarehouseId());
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return view(current); // nothing changed: no new version, no audit entry
        }
        UUID userId = TenantContext.userId().orElse(null);
        if (current.version() == 0 && current.updatedAt() == null) {
            store.insert(tenantId, branchId, c.defaultInWarehouseId(), c.defaultOutWarehouseId(), userId,
                    clock.instant());
        } else {
            store.update(tenantId, branchId, c.defaultInWarehouseId(), c.defaultOutWarehouseId(), userId,
                    clock.instant());
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.WAREHOUSE_SETTING, branchId,
                "Changed default warehouses of " + current.branchName()).before(before).after(after));
        return view(store.find(tenantId, branchId, false).orElseThrow());
    }

    private void requireUsable(UUID tenantId, UUID branchId, UUID warehouseId) {
        if (warehouseId != null && !store.usableWarehouse(tenantId, branchId, warehouseId)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_DEFAULT_WAREHOUSE_INVALID",
                    "Choose an active warehouse of this branch.");
        }
    }

    private static Map<String, Object> values(UUID in, UUID out) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("defaultInWarehouseId", in);
        m.put("defaultOutWarehouseId", out);
        return m;
    }

    private static BranchSetting view(Row r) {
        return new BranchSetting(r.branchId(), r.branchName(), r.branchCode(), r.activeWarehouses(), r.defaultInId(),
                r.defaultOutId(), r.updatedAt(), r.version());
    }
}
