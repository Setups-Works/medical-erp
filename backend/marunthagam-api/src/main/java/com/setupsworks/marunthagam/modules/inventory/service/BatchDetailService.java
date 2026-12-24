package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.domain.BatchStatus;
import com.setupsworks.marunthagam.modules.inventory.domain.BatchStatusRules;
import com.setupsworks.marunthagam.modules.inventory.domain.ExpiryState;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchCategoryStore;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchDetailStore;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchDetailStore.Batch;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * One batch (/inventory/batches/[id]): its facts and stock (INV-01), its movement ledger (INV-02) and blocking,
 * recalling or releasing it (INV-20). Reading needs {@code inventory.stock.view}, changing the status
 * {@code inventory.batch.block}. A status change applies to the same batch (medicine, batch number, expiry date) in
 * every branch. No stock moves. Selling is not built, so nothing yet refuses a blocked batch at a counter; stock
 * adjustments already refuse to add stock to one.
 */
@Service
public class BatchDetailService {

    public static final String BLOCK = "inventory.batch.block";

    private final BatchDetailStore store;
    private final BatchCategoryStore categories;
    private final InventoryProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    BatchDetailService(BatchDetailStore store, BatchCategoryStore categories, InventoryProperties properties, PermissionChecker permissions,
            AuditRecorder audit, Clock clock) {
        this.store = store;
        this.categories = categories;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** The same batch elsewhere. Quantities and money are decimal text with 4 decimals. */
    public record SameBatch(UUID id, String branchName, String mrp, String qty, String status) {
    }

    public record BatchDetail(UUID id, UUID itemId, String itemCode, String itemName, UUID branchId, String branchName,
            String batchNo, LocalDate mfgDate, LocalDate expiryDate, String mrp, String ptr, String purchaseRate,
            String landedCost, String qty, String value, String status, String blockReason, long daysToExpiry,
            ExpiryState expiryState, UUID categoryId, String categoryCode, String categoryName, long version, List<SameBatch> elsewhere) {
    }

    public record BatchMovement(UUID id, Instant occurredAt, String movementType, String qtyChange, String sourceType,
            String sourceNo) {
    }

    public record BatchMovementPage(List<BatchMovement> items, int page, int size, long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public BatchDetail get(UUID id) {
        permissions.require(StockService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, batch(tenantId, id));
    }

    @Transactional(readOnly = true)
    public BatchMovementPage movements(UUID id, int page, int size) {
        permissions.require(StockService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        batch(tenantId, id);
        long total = store.countMovements(tenantId, id);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<BatchMovement> rows = offset >= total ? List.of()
                : store.movements(tenantId, id, (int) offset, size).stream()
                        .map(m -> new BatchMovement(m.id(), m.occurredAt(), m.movementType(),
                                StockRules.text(m.qtyChange()), m.sourceType(), m.sourceNo()))
                        .toList();
        return new BatchMovementPage(rows, page, size, total, StockService.pages(total, size));
    }

    @Transactional
    public BatchDetail changeStatus(UUID id, String status, String reason, String ifMatch) {
        permissions.require(BLOCK);
        UUID tenantId = TenantContext.requireTenantId();
        Batch batch = batch(tenantId, id);
        BatchStatus to = parse(status);
        String why = reason == null ? "" : reason.trim().replaceAll("\\s+", " ");
        if (why.length() < BatchStatusRules.REASON_MIN || why.length() > BatchStatusRules.REASON_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_BATCH_REASON_INVALID", "Give a reason of "
                    + BatchStatusRules.REASON_MIN + " to " + BatchStatusRules.REASON_MAX + " characters.");
        }
        long seen = Versions.fromIfMatch(ifMatch);
        store.lockSameBatch(tenantId, batch);
        Batch current = batch(tenantId, id); // read again under the lock
        if (current.version() != seen) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this batch. Reload and try again.");
        }
        if (!BatchStatusRules.allowed(BatchStatus.valueOf(current.status()), to)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_BATCH_STATUS_NOT_ALLOWED",
                    "A " + word(current.status()) + " batch can't be made " + word(to.name()) + ".");
        }
        Instant now = clock.instant();
        String kept = to == BatchStatus.ACTIVE ? null : why;
        // Elsewhere, only rows that may make the same move are changed: releasing a block never touches a row that is
        // already active, and blocking never turns a recalled row into a block.
        for (Batch b : store.sameBatch(tenantId, current)) {
            if (!BatchStatusRules.allowed(BatchStatus.valueOf(b.status()), to)) {
                continue;
            }
            store.setStatus(tenantId, b.id(), to.name(), kept, TenantContext.userId().orElse(null), now);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BATCH, b.id(),
                    verb(to) + " batch " + b.batchNo() + " of " + b.itemName() + " at " + b.branchName())
                    .before(values(b.status(), b.blockReason())).after(values(to.name(), why)));
        }
        return detail(tenantId, batch(tenantId, id));
    }

    /**
     * Gives this batch a batch category, or takes it off (categoryId null) (IJX-03). Needs
     * {@code inventory.batchcategory.manage} and If-Match. Only this batch row changes (other branches' rows of the same
     * batch keep their own category). A new category must exist in this business and be active; keeping a category that
     * was made inactive later is fine. Choosing what it already has changes nothing and writes no audit entry. No stock
     * moves.
     */
    @Transactional
    public BatchDetail changeCategory(UUID id, UUID categoryId, String ifMatch) {
        permissions.require(BatchCategoryService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        batch(tenantId, id);
        long seen = Versions.fromIfMatch(ifMatch);
        store.lock(tenantId, id);
        Batch current = batch(tenantId, id); // read again under the lock
        if (current.version() != seen) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this batch. Reload and try again.");
        }
        if (Objects.equals(current.categoryId(), categoryId)) {
            return detail(tenantId, current);
        }
        String newCode = null;
        String newName = null;
        if (categoryId != null) {
            BatchCategoryStore.Row row = categories.find(tenantId, categoryId, false).orElseThrow(
                    () -> new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BATCH_CATEGORY_NOT_FOUND",
                            "This batch category doesn't exist."));
            if (!row.values().active()) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_BATCH_CATEGORY_INACTIVE",
                        "This batch category is inactive. Make it active first, or choose another.");
            }
            newCode = row.values().code();
            newName = row.values().name();
        }
        store.setCategory(tenantId, id, categoryId, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BATCH, id,
                (categoryId == null ? "Removed the category of batch " : "Set the category of batch ") + current.batchNo()
                        + " of " + current.itemName() + " at " + current.branchName())
                .before(categoryValues(current.categoryCode(), current.categoryName()))
                .after(categoryValues(newCode, newName)));
        return detail(tenantId, batch(tenantId, id));
    }

    private static Map<String, Object> categoryValues(String code, String name) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("categoryCode", code);
        m.put("categoryName", name);
        return m;
    }

    private Batch batch(UUID tenantId, UUID id) {
        return store.find(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "INVENTORY_BATCH_NOT_FOUND", "This batch doesn't exist."));
    }

    private BatchDetail detail(UUID tenantId, Batch b) {
        LocalDate today = StockRules.today(clock);
        BigDecimal value = StockRules.batchValue(b.qty(), StockRules.unitCost(b.landedCost(), b.purchaseRate()));
        List<SameBatch> elsewhere = store.sameBatch(tenantId, b).stream().filter(o -> !o.id().equals(b.id()))
                .map(o -> new SameBatch(o.id(), o.branchName(), StockRules.text(o.mrp()), StockRules.text(o.qty()),
                        o.status()))
                .toList();
        return new BatchDetail(b.id(), b.itemId(), b.itemCode(), b.itemName(), b.branchId(), b.branchName(),
                b.batchNo(), b.mfgDate(), b.expiryDate(), StockRules.text(b.mrp()), optional(b.ptr()),
                optional(b.purchaseRate()), optional(b.landedCost()), StockRules.text(b.qty()), optional(value),
                b.status(), b.blockReason(), StockRules.daysToExpiry(b.expiryDate(), today),
                StockRules.expiryState(b.expiryDate(), today, properties.nearExpiryDays()), b.categoryId(), b.categoryCode(),
                b.categoryName(), b.version(), elsewhere);
    }

    private static BatchStatus parse(String status) {
        for (BatchStatus s : BatchStatus.values()) {
            if (s.name().equals(status)) {
                return s;
            }
        }
        throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_BATCH_STATUS_INVALID",
                "Choose a status from the list.");
    }

    private static String optional(BigDecimal v) {
        return v == null ? null : StockRules.text(v);
    }

    private static String word(String status) {
        return status.toLowerCase(Locale.ROOT);
    }

    private static String verb(BatchStatus to) {
        return switch (to) {
            case BLOCKED -> "Blocked";
            case RECALLED -> "Recalled";
            case ACTIVE -> "Released";
        };
    }

    private static Map<String, Object> values(String status, String reason) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", status);
        m.put("reason", reason);
        return m;
    }
}
