package com.setupsworks.marunthagam.modules.inventory.service;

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
import com.setupsworks.marunthagam.modules.inventory.domain.ReorderRules;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderStore;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderStore.Level;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderStore.LevelValues;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore.ItemHeader;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reorder levels (minimum, maximum, fixed reorder quantity) per medicine and branch, the input of the Low stock page.
 * Listing needs {@code inventory.lowstock.view} or {@code inventory.reorder.manage}; setting and removing need
 * {@code inventory.reorder.manage}. One level per (branch, medicine); saving is an upsert: a new level needs no
 * If-Match, changing an existing one needs it (its version). Removing a level is a hard delete of this setting (it is
 * configuration, not a document) and is audited with the old values. Everything is audited.
 */
@Service
public class ReorderLevelService {

    public static final String MANAGE = "inventory.reorder.manage";

    private final ReorderStore store;
    private final StockStore stock;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ReorderLevelService(ReorderStore store, StockStore stock, PermissionChecker permissions, AuditRecorder audit,
            Clock clock) {
        this.store = store;
        this.stock = stock;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record ReorderLevel(UUID id, UUID itemId, String itemCode, String itemName, UUID branchId,
            String branchName, String minQty, String maxQty, String reorderQty, java.time.Instant updatedAt,
            long version) {
    }

    public record ReorderLevelPage(List<ReorderLevel> items, int page, int size, long totalItems, int totalPages) {
    }

    /** What the client sent: quantity text (4 decimals at most), maxQty / reorderQty null when not set. */
    public record LevelChange(String minQty, String maxQty, String reorderQty) {
    }

    public record Saved(ReorderLevel level, boolean created) {
    }

    @Transactional(readOnly = true)
    public ReorderLevelPage list(UUID branchId, String q, int page, int size) {
        if (!permissions.has(LowStockService.VIEW) && !permissions.has(MANAGE)) {
            permissions.require(LowStockService.VIEW); // answers 403 COMMON_PERMISSION_DENIED
        }
        UUID tenantId = TenantContext.requireTenantId();
        String search = StockService.search(q);
        if (branchId != null) {
            checkBranch(tenantId, branchId);
        }
        long offset = (long) page * size;
        ReorderStore.Page<Level> rows = store.levels(tenantId, branchId, search,
                (int) Math.min(offset, Integer.MAX_VALUE), size);
        return new ReorderLevelPage(rows.rows().stream().map(ReorderLevelService::view).toList(), page, size,
                rows.total(), StockService.pages(rows.total(), size));
    }

    /** Creates the level, or changes it when {@code version} (If-Match) matches the current one. */
    @Transactional
    public Saved save(UUID itemId, UUID branchId, LevelChange c, Long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        ItemHeader item = item(tenantId, itemId);
        checkBranch(tenantId, branchId);
        LevelValues next = values(c);
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();

        Level current = store.find(tenantId, branchId, itemId, true).orElse(null);
        if (current == null) {
            if (version != null) {
                throw conflict(); // the level it was read from has been removed since
            }
            try {
                store.insert(tenantId, branchId, itemId, next, userId, now);
            } catch (DuplicateKeyException e) {
                throw conflict(); // another save created it between the check and the insert
            }
            Level saved = store.find(tenantId, branchId, itemId, false).orElseThrow();
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ITEM_BRANCH_SETTING, saved.id(),
                    "Set reorder level of " + item.name() + " at " + saved.branchName()).after(auditValues(next)));
            return new Saved(view(saved), true);
        }
        if (version == null) {
            throw new MarunthagamException(HttpStatus.PRECONDITION_REQUIRED, "COMMON_PRECONDITION_REQUIRED",
                    "Reload the page and try again.");
        }
        if (current.version() != version) {
            throw conflict();
        }
        LevelValues old = new LevelValues(current.minQty(), current.maxQty(), current.reorderQty());
        Map<String, Object> before = auditValues(old);
        Map<String, Object> after = auditValues(next);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return new Saved(view(current), false); // nothing changed: no new version, no audit entry
        }
        store.update(tenantId, branchId, itemId, next, userId, now);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM_BRANCH_SETTING, current.id(),
                "Changed reorder level of " + item.name() + " at " + current.branchName()).before(before)
                .after(after));
        return new Saved(view(store.find(tenantId, branchId, itemId, false).orElseThrow()), false);
    }

    @Transactional
    public void remove(UUID itemId, UUID branchId, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        item(tenantId, itemId);
        checkBranch(tenantId, branchId);
        Level current = store.find(tenantId, branchId, itemId, true).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "INVENTORY_REORDER_LEVEL_NOT_FOUND",
                "This medicine has no reorder level at this branch."));
        if (current.version() != version) {
            throw conflict();
        }
        store.delete(tenantId, branchId, itemId);
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.ITEM_BRANCH_SETTING, current.id(),
                "Removed reorder level of " + current.itemName() + " at " + current.branchName())
                .before(auditValues(new LevelValues(current.minQty(), current.maxQty(), current.reorderQty()))));
    }

    /** Parses and checks the three quantities; the rules are in {@link ReorderRules}. */
    static LevelValues values(LevelChange c) {
        BigDecimal min = quantity(c.minQty(), "minQty");
        BigDecimal max = c.maxQty() == null ? null : quantity(c.maxQty(), "maxQty");
        BigDecimal reorder = c.reorderQty() == null ? null : quantity(c.reorderQty(), "reorderQty");
        if (!ReorderRules.maxFitsMin(min, max)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_REORDER_MAX_BELOW_MIN",
                    "The maximum can't be lower than the minimum.");
        }
        if (!ReorderRules.reorderQtyPositive(reorder)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_REORDER_QTY_INVALID",
                    "The reorder quantity must be more than zero.");
        }
        return new LevelValues(min, max, reorder);
    }

    private static BigDecimal quantity(String text, String field) {
        return ReorderRules.parseQty(text).orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST,
                "COMMON_VALIDATION_FAILED", "Use a number with up to 4 decimals.")
                .setProperty("errors", List.of(Map.of("field", field, "code", "Pattern",
                        "message", "Use a number with up to 4 decimals, like 10 or 2.5."))));
    }

    private static Map<String, Object> auditValues(LevelValues v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("minQty", StockRules.text(v.minQty()));
        m.put("maxQty", LowStockService.optional(v.maxQty()));
        m.put("reorderQty", LowStockService.optional(v.reorderQty()));
        return m;
    }

    private static ReorderLevel view(Level l) {
        return new ReorderLevel(l.id(), l.itemId(), l.itemCode(), l.itemName(), l.branchId(), l.branchName(),
                StockRules.text(l.minQty()), LowStockService.optional(l.maxQty()),
                LowStockService.optional(l.reorderQty()), l.updatedAt(), l.version());
    }

    private ItemHeader item(UUID tenantId, UUID itemId) {
        return stock.item(tenantId, itemId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "INVENTORY_ITEM_NOT_FOUND", "This medicine doesn't exist."));
    }

    /** A branch of another tenant is "not found", never "forbidden". */
    private void checkBranch(UUID tenantId, UUID branchId) {
        if (!stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }
}
