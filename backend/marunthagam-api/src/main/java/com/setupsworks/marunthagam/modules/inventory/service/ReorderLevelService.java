package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.domain.ItemBranchSetting;
import com.setupsworks.marunthagam.modules.inventory.domain.ReorderRules;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.dto.request.ReorderLevelRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ReorderLevelPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ReorderLevelResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.ReorderLevelMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.ItemBranchSettingRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderLevelQueries.Level;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderLevelQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries.ItemHeader;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries;
import com.setupsworks.marunthagam.security.TenantContext;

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

    private final ItemBranchSettingRepository levels;
    private final ReorderLevelQueries store;
    private final StockQueries stock;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ReorderLevelMapper mapper;

    ReorderLevelService(ItemBranchSettingRepository levels, ReorderLevelQueries store, StockQueries stock, AuditRecorder audit,
            Clock clock, ReorderLevelMapper mapper) {
        this.mapper = mapper;
        this.levels = levels;
        this.store = store;
        this.stock = stock;
        this.audit = audit;
        this.clock = clock;
    }

    /** Checked quantities; {@code maxQty} and {@code reorderQty} are null when not set. */
    record LevelValues(BigDecimal minQty, BigDecimal maxQty, BigDecimal reorderQty) {
    }

    public record Saved(ReorderLevelResponse level, boolean created) {
    }

    @Transactional(readOnly = true)
    public ReorderLevelPageResponse list(UUID branchId, String q, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = StockService.search(q);
        if (branchId != null) {
            checkBranch(tenantId, branchId);
        }
        long offset = (long) page * size;
        ReorderLevelQueries.Page<Level> rows = store.levels(tenantId, branchId, search,
                (int) Math.min(offset, Integer.MAX_VALUE), size);
        return new ReorderLevelPageResponse(rows.rows().stream().map(mapper::toLevel).toList(), page, size,
                rows.total(), StockService.pages(rows.total(), size));
    }

    /** Creates the level, or changes it when {@code version} (If-Match) matches the current one. */
    @Transactional
    public Saved save(UUID itemId, ReorderLevelRequest c, Long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID branchId = c.branchId();
        ItemHeader item = item(tenantId, itemId);
        checkBranch(tenantId, branchId);
        LevelValues next = values(c);
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();

        levels.lockKey("reorder-level:" + tenantId + ":" + branchId + ":" + itemId);
        ItemBranchSetting current = levels.findForUpdate(tenantId, branchId, itemId).orElse(null);
        if (current == null) {
            if (version != null) {
                throw conflict(); // the level it was read from has been removed since
            }
            levels.save(new ItemBranchSetting(tenantId, branchId, itemId, next.minQty(), next.maxQty(), next.reorderQty(), userId, now));
            Level saved = level(tenantId, branchId, itemId);
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ITEM_BRANCH_SETTING, saved.id(),
                    "Set reorder level of " + item.name() + " at " + saved.branchName()).after(auditValues(next)));
            return new Saved(mapper.toLevel(saved), true);
        }
        if (version == null) {
            throw new MarunthagamException(ErrorKind.VERSION_REQUIRED, "COMMON_PRECONDITION_REQUIRED",
                    "Reload the page and try again.");
        }
        if (current.getVersion() != version) {
            throw conflict();
        }
        Map<String, Object> before = auditValues(valuesOf(current));
        Map<String, Object> after = auditValues(next);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return new Saved(mapper.toLevel(level(tenantId, branchId, itemId)), false); // nothing changed: no new version, no audit entry
        }
        current.change(next.minQty(), next.maxQty(), next.reorderQty(), userId, now);
        Level saved = level(tenantId, branchId, itemId);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM_BRANCH_SETTING, saved.id(),
                "Changed reorder level of " + item.name() + " at " + saved.branchName()).before(before).after(after));
        return new Saved(mapper.toLevel(saved), false);
    }

    @Transactional
    public void remove(UUID itemId, UUID branchId, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        item(tenantId, itemId);
        checkBranch(tenantId, branchId);
        ItemBranchSetting current = levels.findForUpdate(tenantId, branchId, itemId).orElseThrow(() -> new MarunthagamException(
                ErrorKind.NOT_FOUND, "INVENTORY_REORDER_LEVEL_NOT_FOUND", "This medicine has no reorder level at this branch."));
        if (current.getVersion() != version) {
            throw conflict();
        }
        Level removed = level(tenantId, branchId, itemId);
        levels.delete(current);
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.ITEM_BRANCH_SETTING, removed.id(),
                "Removed reorder level of " + removed.itemName() + " at " + removed.branchName())
                .before(auditValues(valuesOf(current))));
    }

    private Level level(UUID tenantId, UUID branchId, UUID itemId) {
        return store.find(tenantId, branchId, itemId).orElseThrow();
    }

    private static LevelValues valuesOf(ItemBranchSetting s) {
        return new LevelValues(s.getMinQty(), s.getMaxQty(), s.getReorderQty());
    }

    /** Parses and checks the three quantities; the rules are in {@link ReorderRules}. */
    static LevelValues values(ReorderLevelRequest c) {
        BigDecimal min = quantity(c.minQty(), "minQty");
        BigDecimal max = c.maxQty() == null ? null : quantity(c.maxQty(), "maxQty");
        BigDecimal reorder = c.reorderQty() == null ? null : quantity(c.reorderQty(), "reorderQty");
        if (!ReorderRules.maxFitsMin(min, max)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_REORDER_MAX_BELOW_MIN",
                    "The maximum can't be lower than the minimum.");
        }
        if (!ReorderRules.reorderQtyPositive(reorder)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_REORDER_QTY_INVALID",
                    "The reorder quantity must be more than zero.");
        }
        return new LevelValues(min, max, reorder);
    }

    private static BigDecimal quantity(String text, String field) {
        return ReorderRules.parseQty(text).orElseThrow(() -> new MarunthagamException(ErrorKind.INVALID,
                "COMMON_VALIDATION_FAILED", "Use a number with up to 4 decimals.")
                .setProperty("errors", List.of(Map.of("field", field, "code", "Pattern",
                        "message", "Use a number with up to 4 decimals, like 10 or 2.5."))));
    }

    private static Map<String, Object> auditValues(LevelValues v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("minQty", StockRules.text(v.minQty()));
        m.put("maxQty", text(v.maxQty()));
        m.put("reorderQty", text(v.reorderQty()));
        return m;
    }

    private static String text(BigDecimal v) {
        return v == null ? null : StockRules.text(v);
    }

    private ItemHeader item(UUID tenantId, UUID itemId) {
        return stock.item(tenantId, itemId).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND,
                "INVENTORY_ITEM_NOT_FOUND", "This medicine doesn't exist."));
    }

    /** A branch of another tenant is "not found", never "forbidden". */
    private void checkBranch(UUID tenantId, UUID branchId) {
        if (!stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }
}
