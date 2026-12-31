package com.setupsworks.marunthagam.modules.inventory.service;

import com.setupsworks.marunthagam.modules.approval.api.ApprovalHandler;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Component;

/**
 * The approval inbox's decisions on stock adjustments (PLT-19): approving or rejecting a STOCK_ADJUSTMENT request does exactly what the adjustment page does, through the same service, so the
 * same permission ({@code inventory.adjustment.approve}), the same maker-checker rule and the same transaction apply: the ledger moves with the decision or neither happens. Withdrawing is the
 * writer's only.
 */
@Component
class StockAdjustmentApprovals implements ApprovalHandler {

    private final StockAdjustmentService service;
    private final StockAdjustmentStore store;

    StockAdjustmentApprovals(StockAdjustmentService service, StockAdjustmentStore store) {
        this.service = service;
        this.store = store;
    }

    @Override
    public String type() {
        return "STOCK_ADJUSTMENT";
    }

    @Override
    public void approved(Request r) {
        service.approve(r.entityId(), version(r), r.note());
    }

    @Override
    public void rejected(Request r) {
        service.reject(r.entityId(), version(r), r.note());
    }

    @Override
    public void cancelled(Request r) {
        service.cancel(r.entityId(), version(r));
    }

    private long version(Request r) {
        return store.find(TenantContext.requireTenantId(), r.entityId(), false).map(StockAdjustmentStore.Header::version).orElse(0L);
    }
}
