package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.domain.BatchStatus;
import com.setupsworks.marunthagam.modules.inventory.domain.ExpiryState;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.domain.StockView;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore.BatchRow;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore.BatchStockRow;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore.ItemHeader;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore.StockRow;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The stock overview (/inventory/stock, INV-10 + RPT-04), read only: current stock per medicine, its batches and its
 * movement history. Needs {@code inventory.stock.view}; the tenant comes from the token. Nothing posts stock yet, so
 * the lists are empty for a real tenant until goods receipt and sales exist.
 *
 * <p>Rules (this task's own, Prakalya to confirm): stock is valued batch by batch at the cost it came in at (landed
 * cost, else purchase rate); a batch with neither has no value; the near-expiry window is
 * {@code meno.inventory.near-expiry-days}; a medicine appears once it has a batch. See {@link StockRules}.
 * A user's branch restriction (user_branch) is not applied yet: every branch of the tenant can be read.
 */
@Service
public class StockService {

    public static final String VIEW = "inventory.stock.view";

    static final int MIN_SEARCH = 2;

    private final StockStore store;
    private final InventoryProperties properties;
    private final PermissionChecker permissions;
    private final Clock clock;

    StockService(StockStore store, InventoryProperties properties, PermissionChecker permissions, Clock clock) {
        this.store = store;
        this.properties = properties;
        this.permissions = permissions;
        this.clock = clock;
    }

    /** Quantities and money are exact decimal strings with 4 dp ("10.0000"), never JSON numbers. */
    public record StockLine(UUID itemId, String itemCode, String itemName, String onHandQty, long batchCount,
            String stockValue, LocalDate earliestExpiry, boolean hasExpired, boolean hasNearExpiry,
            @Schema(description = "Rack it is kept on; several codes when branches differ") String racks) {
    }

    /** Over the whole filtered set, not just the page. */
    public record StockTotals(String totalValue, String totalQty, long itemCount) {
    }

    /** API_GUIDELINES.md page envelope plus the totals. */
    public record StockPage(List<StockLine> items, int page, int size, long totalItems, int totalPages,
            StockTotals totals) {
    }

    public record StockItem(UUID id, String code, String name) {
    }

    public record StockBatch(UUID id, UUID branchId, String branchName, String batchNo, LocalDate mfgDate,
            LocalDate expiryDate, String mrp, String ptr, String purchaseRate, String landedCost, String qty,
            String value, String status, long daysToExpiry, ExpiryState expiryState) {
    }

    public record StockBatches(StockItem item, List<StockBatch> batches) {
    }

    /** A batch for the adjustment form's picker; {@code expiryState} is as in {@link StockBatch}. */
    public record PickableBatch(UUID batchId, UUID itemId, String itemCode, String itemName, String batchNo,
            UUID branchId, String branchName, LocalDate expiryDate, long daysToExpiry, ExpiryState expiryState,
            String mrp, String qty, String status) {
    }

    public record PickableBatchPage(List<PickableBatch> items, int page, int size, long totalItems, int totalPages) {
    }

    public record StockMovement(UUID id, Instant occurredAt, String movementType, String qtyChange, UUID batchId,
            String batchNo, UUID branchId, String sourceType, UUID sourceId) {
    }

    public record StockMovementPage(StockItem item, List<StockMovement> items, int page, int size, long totalItems,
            int totalPages) {
    }

    /** One batch on the Batch stock list (/inventory/batches, INV-01): the batch, its medicine and its branch. */
    public record BatchStockLine(UUID id, UUID itemId, String itemCode, String itemName, UUID branchId,
            String branchName, String batchNo, LocalDate mfgDate, LocalDate expiryDate, String mrp, String ptr,
            String purchaseRate, String landedCost, String qty, String value, String status, long daysToExpiry,
            ExpiryState expiryState) {
    }

    /** Over the whole filtered set of batches, not just the page. */
    public record BatchStockTotals(String totalValue, String totalQty, long batchCount) {
    }

    public record BatchStockPage(List<BatchStockLine> items, int page, int size, long totalItems, int totalPages,
            BatchStockTotals totals) {
    }

    public record StockBranch(UUID id, String code, String name) {
    }

    @Transactional(readOnly = true)
    public StockPage list(String q, UUID branchId, StockView view, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = search(q);
        checkBranch(tenantId, branchId);
        LocalDate today = StockRules.today(clock);
        LocalDate nearLimit = StockRules.nearExpiryLimit(today, properties.nearExpiryDays());
        StockStore.Totals totals = store.totals(tenantId, branchId, search, view, today, nearLimit);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<StockLine> rows = offset >= totals.itemCount() ? List.of()
                : store.page(tenantId, branchId, search, view, today, nearLimit, (int) offset, size).stream()
                        .map(StockService::line).toList();
        return new StockPage(rows, page, size, totals.itemCount(), pages(totals.itemCount(), size),
                new StockTotals(StockRules.text(totals.value()), StockRules.text(totals.qty()), totals.itemCount()));
    }

    /**
     * Batch-wise stock (INV-01): one line per batch, earliest expiry first. {@code view} works per batch: ALL lists
     * every batch (also with nothing on hand), IN_STOCK those with stock, NEAR_EXPIRY / EXPIRED those with stock in
     * that expiry state. q searches medicine name, code and batch no.
     */
    @Transactional(readOnly = true)
    public BatchStockPage batchList(String q, UUID branchId, StockView view, BatchStatus status, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = search(q);
        checkBranch(tenantId, branchId);
        LocalDate today = StockRules.today(clock);
        LocalDate nearLimit = StockRules.nearExpiryLimit(today, properties.nearExpiryDays());
        StockStore.BatchTotals totals = store.batchTotals(tenantId, branchId, search, view, status, today, nearLimit);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<BatchStockLine> rows = offset >= totals.batchCount() ? List.of()
                : store.batchPage(tenantId, branchId, search, view, status, today, nearLimit, (int) offset, size)
                        .stream().map(b -> batchLine(b, today)).toList();
        return new BatchStockPage(rows, page, size, totals.batchCount(), pages(totals.batchCount(), size),
                new BatchStockTotals(StockRules.text(totals.value()), StockRules.text(totals.qty()),
                        totals.batchCount()));
    }

    /** The tenant's branches, so the stock screens can filter by branch (same permission as the stock itself). */
    @Transactional(readOnly = true)
    public List<StockBranch> branches() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return store.branches(tenantId).stream().map(b -> new StockBranch(b.id(), b.code(), b.name())).toList();
    }

    @Transactional(readOnly = true)
    public StockBatches batches(UUID itemId, UUID branchId, boolean includeEmpty) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        StockItem item = item(tenantId, itemId);
        checkBranch(tenantId, branchId);
        LocalDate today = StockRules.today(clock);
        List<StockBatch> batches = store.batches(tenantId, itemId, branchId, includeEmpty).stream()
                .map(b -> batch(b, today)).toList();
        return new StockBatches(item, batches);
    }

    /**
     * Batches (with or without stock) to pick from when writing an adjustment. Either {@code inventory.stock.view} or
     * {@code inventory.adjustment.create} is enough, because the person who writes an adjustment must be able to find
     * the batch even without the right to browse stock. {@code expiredOnly} keeps only batches whose expiry date is
     * before today and that still have stock (the supplier expiry return picks from these).
     */
    @Transactional(readOnly = true)
    public PickableBatchPage pickBatches(String q, UUID branchId, boolean expiredOnly, int page, int size) {
        if (!permissions.has(VIEW) && !permissions.has(StockAdjustmentService.CREATE)) {
            permissions.require(VIEW); // answers 403 COMMON_PERMISSION_DENIED
        }
        UUID tenantId = TenantContext.requireTenantId();
        String search = search(q);
        checkBranch(tenantId, branchId);
        LocalDate today = StockRules.today(clock);
        // "Today" is the server's (the shop's time zone), never the browser's.
        LocalDate expiredBefore = expiredOnly ? today : null;
        long total = store.countPickable(tenantId, branchId, search, expiredBefore);
        long offset = (long) page * size;
        List<PickableBatch> rows = offset >= total ? List.of()
                : store.pickable(tenantId, branchId, search, expiredBefore, (int) offset, size).stream()
                        .map(r -> new PickableBatch(r.batchId(), r.itemId(), r.itemCode(), r.itemName(), r.batchNo(),
                                r.branchId(), r.branchName(), r.expiryDate(),
                                StockRules.daysToExpiry(r.expiryDate(), today),
                                StockRules.expiryState(r.expiryDate(), today, properties.nearExpiryDays()),
                                StockRules.text(r.mrp()), StockRules.text(r.qty()), r.status()))
                        .toList();
        return new PickableBatchPage(rows, page, size, total, pages(total, size));
    }

    @Transactional(readOnly = true)
    public StockMovementPage movements(UUID itemId, UUID branchId, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        StockItem item = item(tenantId, itemId);
        checkBranch(tenantId, branchId);
        long total = store.countMovements(tenantId, itemId, branchId);
        long offset = (long) page * size;
        List<StockMovement> rows = offset >= total ? List.of()
                : store.movements(tenantId, itemId, branchId, (int) offset, size).stream()
                        .map(m -> new StockMovement(m.id(), m.occurredAt(), m.movementType(),
                                StockRules.text(m.qtyChange()), m.batchId(), m.batchNo(), m.branchId(),
                                m.sourceType(), m.sourceId()))
                        .toList();
        return new StockMovementPage(item, rows, page, size, total, pages(total, size));
    }

    private static StockLine line(StockRow r) {
        return new StockLine(r.itemId(), r.itemCode(), r.itemName(), StockRules.text(r.onHand()), r.batchCount(),
                StockRules.text(r.stockValue()), r.earliestExpiry(), r.expiredBatches() > 0,
                r.nearExpiryBatches() > 0, r.racks());
    }

    private StockBatch batch(BatchRow b, LocalDate today) {
        BigDecimal value = StockRules.batchValue(b.qty(), StockRules.unitCost(b.landedCost(), b.purchaseRate()));
        return new StockBatch(b.id(), b.branchId(), b.branchName(), b.batchNo(), b.mfgDate(), b.expiryDate(),
                StockRules.text(b.mrp()), optional(b.ptr()), optional(b.purchaseRate()), optional(b.landedCost()),
                StockRules.text(b.qty()), value == null ? null : StockRules.text(value), b.status(),
                StockRules.daysToExpiry(b.expiryDate(), today),
                StockRules.expiryState(b.expiryDate(), today, properties.nearExpiryDays()));
    }

    private BatchStockLine batchLine(BatchStockRow b, LocalDate today) {
        BigDecimal value = StockRules.batchValue(b.qty(), StockRules.unitCost(b.landedCost(), b.purchaseRate()));
        return new BatchStockLine(b.id(), b.itemId(), b.itemCode(), b.itemName(), b.branchId(), b.branchName(),
                b.batchNo(), b.mfgDate(), b.expiryDate(), StockRules.text(b.mrp()), optional(b.ptr()),
                optional(b.purchaseRate()), optional(b.landedCost()), StockRules.text(b.qty()),
                value == null ? null : StockRules.text(value), b.status(),
                StockRules.daysToExpiry(b.expiryDate(), today),
                StockRules.expiryState(b.expiryDate(), today, properties.nearExpiryDays()));
    }

    private static String optional(BigDecimal v) {
        return v == null ? null : StockRules.text(v);
    }

    private StockItem item(UUID tenantId, UUID itemId) {
        ItemHeader h = store.item(tenantId, itemId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "INVENTORY_ITEM_NOT_FOUND", "This medicine doesn't exist."));
        return new StockItem(h.id(), h.code(), h.name());
    }

    /** A branch of another tenant is "not found", never "forbidden". */
    private void checkBranch(UUID tenantId, UUID branchId) {
        if (branchId != null && !store.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
    }

    static String search(String q) {
        String search = q == null ? null : q.trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            return null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        return search;
    }

    static int pages(long total, int size) {
        return (int) ((total + size - 1) / size);
    }
}
