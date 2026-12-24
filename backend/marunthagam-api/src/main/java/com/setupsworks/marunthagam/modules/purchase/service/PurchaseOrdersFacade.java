package com.setupsworks.marunthagam.modules.purchase.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseOrders;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderStatus;

/** {@link PurchaseOrders} over the Purchase orders page's own service; that service owns the transactions. */
@Service
class PurchaseOrdersFacade implements PurchaseOrders {

    private final PurchaseOrderService orders;

    PurchaseOrdersFacade(PurchaseOrderService orders) {
        this.orders = orders;
    }

    @Override
    public Ref create(UUID supplierId, UUID branchId, LocalDate expectedDate, String notes, List<Line> lines, UUID key) {
        var o = orders.create(new PurchaseOrderService.NewOrder(supplierId, branchId, expectedDate, notes,
                lines.stream().map(l -> new PurchaseOrderService.NewLine(l.itemId(), l.qty(), l.rate())).toList()), key).order();
        return new Ref(o.id(), o.docNo(), o.status());
    }

    @Override
    public Optional<Ref> placed(UUID key) {
        return orders.placed(key).map(o -> new Ref(o.id(), o.docNo(), o.status()));
    }

    @Override
    public Ref get(UUID orderId) {
        var o = orders.get(orderId);
        return new Ref(o.id(), o.docNo(), o.status());
    }

    @Override
    public boolean issue(UUID orderId) {
        var o = orders.get(orderId);
        if (PurchaseOrderStatus.ISSUED.name().equals(o.status())) {
            return true;
        }
        try {
            orders.issue(orderId, Versions.etag(o.version()));
            return true;
        } catch (MarunthagamException e) {
            if (PurchaseOrderService.APPROVAL_REQUIRED.equals(e.code())) {
                return false;
            }
            throw e;
        }
    }

    @Override
    public void cancel(UUID orderId, String reason) {
        var o = orders.get(orderId);
        if (!PurchaseOrderStatus.CANCELLED.name().equals(o.status())) {
            orders.cancel(orderId, reason, Versions.etag(o.version()));
        }
    }
}
