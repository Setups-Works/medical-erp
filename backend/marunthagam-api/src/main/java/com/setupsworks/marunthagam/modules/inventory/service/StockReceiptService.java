package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock;
import com.setupsworks.marunthagam.modules.inventory.api.StockReceipts;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.BatchPrices;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.Posting;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.Received;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** {@link StockReceipts}: batch, balance and the insert-only movement, always inside the document's transaction. */
@Service
class StockReceiptService implements StockReceipts {

    private static final String SOURCE = "PURCHASE_INVOICE";

    private final StockLedger ledger;
    private final Clock clock;
    private final ProhibitedStock prohibited;

    StockReceiptService(StockLedger ledger, Clock clock, ProhibitedStock prohibited) {
        this.prohibited = prohibited;
        this.ledger = ledger;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<UUID> receive(UUID tenantId, UUID branchId, UUID invoiceId, List<ReceiptLine> lines, UUID userId) {
        List<ProhibitedStock.Entry> listed = prohibited.active(tenantId, lines.stream().map(ReceiptLine::itemId).distinct().toList());
        for (ReceiptLine l : lines) {
            ProhibitedStock.covering(listed, l.itemId(), l.batchNo()).ifPresent(e -> {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_ITEM_PROHIBITED",
                        e.itemName() + " " + e.reason() + ", so it can't be taken into stock. Take it off the invoice.");
            });
        }
        Posting p = posting(tenantId, branchId, invoiceId, userId);
        List<UUID> batches = new ArrayList<>();
        for (ReceiptLine l : lines) {
            // The newest purchase sets the batch's prices; the identity columns never change.
            UUID batch = ledger.batch(p, new BatchPrices(l.itemId(), l.batchNo(), l.expiry(), l.mrp(), l.ptr(), l.pts(), l.sellingRate(),
                    l.purchaseRate(), l.landedCost()), true);
            ledger.add(p, batch, l.qty(), l.lineId());
            batches.add(batch);
        }
        return batches;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void reverse(UUID tenantId, UUID branchId, UUID invoiceId, UUID userId) {
        Posting p = posting(tenantId, branchId, invoiceId, userId);
        for (Received r : ledger.received(tenantId, SOURCE, invoiceId)) {
            if (!ledger.take(p, r.batchId(), r.qty(), r.lineId())) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_STOCK_ALREADY_USED",
                        "Some of this stock has already been sold or moved, so the invoice can't be reversed. "
                                + "Use a purchase return instead.");
            }
        }
    }

    private Posting posting(UUID tenantId, UUID branchId, UUID invoiceId, UUID userId) {
        return new Posting(tenantId, branchId, "PURCHASE", SOURCE, invoiceId, userId, clock.instant());
    }
}
