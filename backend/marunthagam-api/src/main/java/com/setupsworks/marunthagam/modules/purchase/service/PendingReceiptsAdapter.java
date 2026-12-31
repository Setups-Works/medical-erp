package com.setupsworks.marunthagam.modules.purchase.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.PendingReceipts;
import com.setupsworks.marunthagam.modules.purchase.repository.OrderReceiptStore;

import org.springframework.stereotype.Component;

/** The same lines as Purchase orders, "Pending lines and merge" (PUR-19). */
@Component
class PendingReceiptsAdapter implements PendingReceipts {

    static final OrderReceiptStore.Filter ANY = new OrderReceiptStore.Filter(null, null, null, List.of());

    private final OrderReceiptStore store;

    PendingReceiptsAdapter(OrderReceiptStore store) {
        this.store = store;
    }

    @Override
    public long openLines(UUID tenantId) {
        return store.count(tenantId, ANY);
    }
}
