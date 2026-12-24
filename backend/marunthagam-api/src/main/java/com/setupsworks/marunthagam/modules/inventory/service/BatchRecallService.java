package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.domain.BatchStatus;
import com.setupsworks.marunthagam.modules.inventory.domain.ExpiryState;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchRecallStore;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Batch recalls (/inventory/recalls, INV-20): every blocked and recalled batch of the tenant, branch by branch, with
 * what is still on hand. Read-only; needs {@code inventory.stock.view}. Who bought a batch (RPT-14) needs sales, which
 * are not built.
 */
@Service
public class BatchRecallService {

    private final BatchRecallStore store;
    private final StockStore stock;
    private final InventoryProperties properties;
    private final PermissionChecker permissions;
    private final Clock clock;

    BatchRecallService(BatchRecallStore store, StockStore stock, InventoryProperties properties,
            PermissionChecker permissions, Clock clock) {
        this.store = store;
        this.stock = stock;
        this.properties = properties;
        this.permissions = permissions;
        this.clock = clock;
    }

    /** Quantities and money are decimal text with 4 decimals. */
    public record RecallLine(UUID id, String itemCode, String itemName, String branchName, String batchNo,
            LocalDate expiryDate, ExpiryState expiryState, String mrp, String qty, String status, String reason) {
    }

    /** totalItems and totalQty cover the whole filtered list, not just this page. */
    public record RecallPage(List<RecallLine> items, int page, int size, long totalItems, int totalPages,
            String totalQty) {
    }

    @Transactional(readOnly = true)
    public RecallPage list(String q, UUID branchId, BatchStatus status, int page, int size) {
        permissions.require(StockService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (status == BatchStatus.ACTIVE) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_BATCH_STATUS_INVALID",
                    "Choose Blocked or Recalled.");
        }
        String search = StockService.search(q);
        if (branchId != null && !stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        LocalDate today = StockRules.today(clock);
        BatchRecallStore.Totals totals = store.totals(tenantId, status, branchId, search);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<RecallLine> rows = offset >= totals.batchCount() ? List.of()
                : store.page(tenantId, status, branchId, search, (int) offset, size).stream()
                        .map(r -> new RecallLine(r.id(), r.itemCode(), r.itemName(), r.branchName(), r.batchNo(),
                                r.expiryDate(),
                                StockRules.expiryState(r.expiryDate(), today, properties.nearExpiryDays()),
                                StockRules.text(r.mrp()), StockRules.text(r.qty()), r.status(), r.reason()))
                        .toList();
        return new RecallPage(rows, page, size, totals.batchCount(), StockService.pages(totals.batchCount(), size),
                StockRules.text(totals.qty()));
    }
}
