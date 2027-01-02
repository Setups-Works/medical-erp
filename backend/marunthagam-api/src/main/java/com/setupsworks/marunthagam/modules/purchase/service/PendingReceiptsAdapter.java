package com.setupsworks.marunthagam.modules.purchase.service;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.PendingReceipts;
import com.setupsworks.marunthagam.modules.purchase.repository.OpenLineFilter;
import com.setupsworks.marunthagam.modules.purchase.repository.OpenOrderLineRepository;

import org.springframework.stereotype.Component;

/** The same lines as Purchase orders, "Pending lines and merge" (PUR-19). */
@Component
class PendingReceiptsAdapter implements PendingReceipts {

    private final OpenOrderLineRepository lines;

    PendingReceiptsAdapter(OpenOrderLineRepository lines) {
        this.lines = lines;
    }

    @Override
    public long openLines(UUID tenantId) {
        return lines.countLines(OpenLineFilter.all(tenantId));
    }
}
