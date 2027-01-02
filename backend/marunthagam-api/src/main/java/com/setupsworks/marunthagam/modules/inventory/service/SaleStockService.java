package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock;
import com.setupsworks.marunthagam.modules.inventory.repository.SaleStockQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.Posting;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The sale side of the stock ledger. The invoice that calls this is the audited record. */
@Service
class SaleStockService implements SaleStock {

    /** A loose sale rounds each part of a pack to 4 decimals; a shortfall this small is that rounding, not stock. */
    private static final BigDecimal ROUNDING_SLACK = new BigDecimal("0.001");

    private final StockLedger ledger;
    private final SaleStockQueries store;
    private final Clock clock;
    private final ProhibitedStock prohibited;
    private final SaleBatchGuard guard;

    SaleStockService(StockLedger ledger, SaleStockQueries store, Clock clock, ProhibitedStock prohibited, SaleBatchGuard guard) {
        this.ledger = ledger;
        this.prohibited = prohibited;
        this.guard = guard;
        this.store = store;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Batch> sellable(UUID tenantId, UUID branchId, Collection<UUID> itemIds, LocalDate lastBlockedDate) {
        if (itemIds.isEmpty()) {
            return List.of();
        }
        return allowed(tenantId, store.sellable(tenantId, branchId, itemIds, lastBlockedDate));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Batch> allSellable(UUID tenantId, UUID branchId, LocalDate lastBlockedDate, int limit) {
        return allowed(tenantId, store.allSellable(tenantId, branchId, lastBlockedDate, limit));
    }

    private List<Batch> allowed(UUID tenantId, List<Batch> batches) {
        List<ProhibitedStock.Entry> listed = prohibited.active(tenantId, batches.stream().map(Batch::itemId).distinct().toList());
        return listed.isEmpty() ? batches : batches.stream()
                .filter(b -> ProhibitedStock.covering(listed, b.itemId(), b.batchNo()).isEmpty()).toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void sell(UUID tenantId, UUID branchId, UUID invoiceId, List<Take> takes, UUID userId) {
        Posting p = new Posting(tenantId, branchId, "SALE", "SALES_INVOICE", invoiceId, userId, clock.instant());
        guard.check(tenantId, branchId, takes.stream().map(Take::batchId).distinct().toList(), false);
        // Batch order, so two counters selling the same batches can't deadlock.
        List<Take> ordered = new ArrayList<>(takes);
        ordered.sort(Comparator.comparing(Take::batchId));
        for (Take t : ordered) {
            if (!ledger.takeNearly(p, t.batchId(), t.qty(), ROUNDING_SLACK, t.lineId(), t.reason())) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_STOCK_SHORT",
                        "This batch doesn't have that much left. Pick the batch again.")
                        .setProperty("batchId", t.batchId().toString());
            }
        }
    }
}
