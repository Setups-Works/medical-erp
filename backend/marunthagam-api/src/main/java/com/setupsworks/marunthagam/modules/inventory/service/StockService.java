package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.domain.BatchStatus;
import com.setupsworks.marunthagam.modules.inventory.domain.ExpiryState;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.dto.request.BatchStatusFilter;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockView;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchStockLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchStockPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.PickableBatchPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.PickableBatchResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockBatchesResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockBatchResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockBranchResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockItemMovementPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockItemMovementResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockItemResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockPageResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.StockMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries.BatchRow;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries.BatchStockRow;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries.StockRow;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries;
import com.setupsworks.marunthagam.security.TenantContext;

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

    static final int MIN_SEARCH = 2;

    private final StockQueries store;
    private final InventoryProperties properties;
    private final Clock clock;
    private final StockMapper mapper;

    StockService(StockQueries store, InventoryProperties properties, Clock clock, StockMapper mapper) {
        this.mapper = mapper;
        this.store = store;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public StockPageResponse list(String q, UUID branchId, StockView view, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = search(q);
        checkBranch(tenantId, branchId);
        LocalDate today = StockRules.today(clock);
        LocalDate nearLimit = StockRules.nearExpiryLimit(today, properties.nearExpiryDays());
        StockQueries.Totals totals = store.totals(tenantId, branchId, search, view, today, nearLimit);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<StockLineResponse> rows = offset >= totals.itemCount() ? List.of()
                : store.page(tenantId, branchId, search, view, today, nearLimit, (int) offset, size).stream()
                        .map(this::line).toList();
        return new StockPageResponse(rows, page, size, totals.itemCount(), pages(totals.itemCount(), size),
                mapper.toTotals(totals));
    }

    /**
     * Batch-wise stock (INV-01): one line per batch, earliest expiry first. {@code view} works per batch: ALL lists
     * every batch (also with nothing on hand), IN_STOCK those with stock, NEAR_EXPIRY / EXPIRED those with stock in
     * that expiry state. q searches medicine name, code and batch no.
     */
    @Transactional(readOnly = true)
    public BatchStockPageResponse batchList(String q, UUID branchId, StockView view, BatchStatusFilter filter, int page, int size) {
        BatchStatus status = filter == null ? null : BatchStatus.valueOf(filter.name());
        UUID tenantId = TenantContext.requireTenantId();
        String search = search(q);
        checkBranch(tenantId, branchId);
        LocalDate today = StockRules.today(clock);
        LocalDate nearLimit = StockRules.nearExpiryLimit(today, properties.nearExpiryDays());
        StockQueries.BatchTotals totals = store.batchTotals(tenantId, branchId, search, view, status, today, nearLimit);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<BatchStockLineResponse> rows = offset >= totals.batchCount() ? List.of()
                : store.batchPage(tenantId, branchId, search, view, status, today, nearLimit, (int) offset, size)
                        .stream().map(b -> batchLine(b, today)).toList();
        return new BatchStockPageResponse(rows, page, size, totals.batchCount(), pages(totals.batchCount(), size),
                mapper.toTotals(totals));
    }

    /** The tenant's branches, so the stock screens can filter by branch (same permission as the stock itself). */
    @Transactional(readOnly = true)
    public List<StockBranchResponse> branches() {
        UUID tenantId = TenantContext.requireTenantId();
        return store.branches(tenantId).stream().map(mapper::toBranch).toList();
    }

    @Transactional(readOnly = true)
    public StockBatchesResponse batches(UUID itemId, UUID branchId, boolean includeEmpty) {
        UUID tenantId = TenantContext.requireTenantId();
        StockItemResponse item = item(tenantId, itemId);
        checkBranch(tenantId, branchId);
        LocalDate today = StockRules.today(clock);
        List<StockBatchResponse> batches = store.batches(tenantId, itemId, branchId, includeEmpty).stream()
                .map(b -> batch(b, today)).toList();
        return new StockBatchesResponse(item, batches);
    }

    /**
     * Batches (with or without stock) to pick from when writing an adjustment. Either {@code inventory.stock.view} or
     * {@code inventory.adjustment.create} is enough, because the person who writes an adjustment must be able to find
     * the batch even without the right to browse stock. {@code expiredOnly} keeps only batches whose expiry date is
     * before today and that still have stock (the supplier expiry return picks from these).
     */
    @Transactional(readOnly = true)
    public PickableBatchPageResponse pickBatches(String q, UUID branchId, boolean expiredOnly, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = search(q);
        checkBranch(tenantId, branchId);
        LocalDate today = StockRules.today(clock);
        // "Today" is the server's (the shop's time zone), never the browser's.
        LocalDate expiredBefore = expiredOnly ? today : null;
        long total = store.countPickable(tenantId, branchId, search, expiredBefore);
        long offset = (long) page * size;
        List<PickableBatchResponse> rows = offset >= total ? List.of()
                : store.pickable(tenantId, branchId, search, expiredBefore, (int) offset, size).stream()
                        .map(r -> mapper.toPickable(r, StockRules.daysToExpiry(r.expiryDate(), today), state(r.expiryDate(), today)))
                        .toList();
        return new PickableBatchPageResponse(rows, page, size, total, pages(total, size));
    }

    @Transactional(readOnly = true)
    public StockItemMovementPageResponse movements(UUID itemId, UUID branchId, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        StockItemResponse item = item(tenantId, itemId);
        checkBranch(tenantId, branchId);
        long total = store.countMovements(tenantId, itemId, branchId);
        long offset = (long) page * size;
        List<StockItemMovementResponse> rows = offset >= total ? List.of()
                : store.movements(tenantId, itemId, branchId, (int) offset, size).stream()
                        .map(mapper::toMovement)
                        .toList();
        return new StockItemMovementPageResponse(item, rows, page, size, total, pages(total, size));
    }

    private StockLineResponse line(StockRow r) {
        return mapper.toLine(r, r.expiredBatches() > 0, r.nearExpiryBatches() > 0);
    }

    private StockBatchResponse batch(BatchRow b, LocalDate today) {
        return mapper.toBatch(b, StockRules.batchValue(b.qty(), StockRules.unitCost(b.landedCost(), b.purchaseRate())),
                StockRules.daysToExpiry(b.expiryDate(), today), state(b.expiryDate(), today));
    }

    private BatchStockLineResponse batchLine(BatchStockRow b, LocalDate today) {
        return mapper.toBatchLine(b, StockRules.batchValue(b.qty(), StockRules.unitCost(b.landedCost(), b.purchaseRate())),
                StockRules.daysToExpiry(b.expiryDate(), today), state(b.expiryDate(), today));
    }

    private ExpiryState state(LocalDate expiry, LocalDate today) {
        return StockRules.expiryState(expiry, today, properties.nearExpiryDays());
    }

    private StockItemResponse item(UUID tenantId, UUID itemId) {
        return mapper.toItem(store.item(tenantId, itemId).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND,
                "INVENTORY_ITEM_NOT_FOUND", "This medicine doesn't exist.")));
    }

    /** A branch of another tenant is "not found", never "forbidden". */
    private void checkBranch(UUID tenantId, UUID branchId) {
        if (branchId != null && !store.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
    }

    static String search(String q) {
        String search = q == null ? null : q.trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            return null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        return search;
    }

    static int pages(long total, int size) {
        return (int) ((total + size - 1) / size);
    }
}
