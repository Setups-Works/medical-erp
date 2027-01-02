package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.api.StockReturns;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.Posting;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** {@link StockReturns}: balance and insert-only movement. The return that calls this is the audited record. */
@Service
class StockReturnService implements StockReturns {

    private final StockLedger ledger;
    private final Clock clock;

    StockReturnService(StockLedger ledger, Clock clock) {
        this.ledger = ledger;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void toSupplier(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId) {
        move(tenantId, branchId, returnId, lines, userId, "PURCHASE_RETURN", true);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void fromCustomer(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId) {
        move(tenantId, branchId, returnId, lines, userId, "SALES_RETURN", false);
    }

    private void move(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId, String type,
            boolean out) {
        Posting p = new Posting(tenantId, branchId, type, type, returnId, userId, clock.instant());
        // Batch order, so two documents touching the same batches can't deadlock.
        for (Line line : lines.stream().sorted(Comparator.comparing(Line::batchId)).toList()) {
            if (!ledger.change(p, line.batchId(), out ? line.qty().negate() : line.qty(), line.lineId())) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_INSUFFICIENT_STOCK",
                        "Not enough stock is available for this batch.")
                        .setProperty("batchId", line.batchId().toString());
            }
        }
    }
}
