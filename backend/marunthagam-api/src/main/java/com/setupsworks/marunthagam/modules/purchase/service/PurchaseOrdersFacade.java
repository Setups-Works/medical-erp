package com.setupsworks.marunthagam.modules.purchase.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseOrders;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderStatus;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseOrderCancelRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseOrderCreateRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseOrderLineRequest;
import com.setupsworks.marunthagam.security.PermissionChecker;

import org.springframework.stereotype.Service;

/**
 * {@link PurchaseOrders} over the Purchase orders page's own service; that service owns the transactions. The signed-in
 * person needs the same permissions as on that page, checked here because no purchase endpoint stands before these calls.
 */
@Service
class PurchaseOrdersFacade implements PurchaseOrders {

    private static final String VIEW = "purchase.order.view";
    private static final String MANAGE = "purchase.order.manage";

    private final PurchaseOrderService orders;
    private final PermissionChecker permissions;

    PurchaseOrdersFacade(PurchaseOrderService orders, PermissionChecker permissions) {
        this.orders = orders;
        this.permissions = permissions;
    }

    @Override
    public Ref create(UUID supplierId, UUID branchId, LocalDate expectedDate, String notes, List<Line> lines, UUID key) {
        permissions.require(MANAGE);
        var o = orders.create(new PurchaseOrderCreateRequest(supplierId, branchId, expectedDate, notes,
                lines.stream().map(l -> new PurchaseOrderLineRequest(l.itemId(), l.qty(), l.rate())).toList()), key).order();
        return new Ref(o.id(), o.docNo(), o.status());
    }

    @Override
    public Optional<Ref> placed(UUID key) {
        permissions.require(VIEW);
        return orders.placed(key).map(o -> new Ref(o.id(), o.docNo(), o.status()));
    }

    @Override
    public Ref get(UUID orderId) {
        permissions.require(VIEW);
        var o = orders.get(orderId);
        return new Ref(o.id(), o.docNo(), o.status());
    }

    @Override
    public boolean issue(UUID orderId) {
        permissions.require(VIEW);
        var o = orders.get(orderId);
        if (PurchaseOrderStatus.ISSUED.name().equals(o.status())) {
            return true;
        }
        try {
            permissions.require(MANAGE);
            orders.issue(orderId, o.version());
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
        permissions.require(VIEW);
        var o = orders.get(orderId);
        if (!PurchaseOrderStatus.CANCELLED.name().equals(o.status())) {
            permissions.require(MANAGE);
            orders.cancel(orderId, new PurchaseOrderCancelRequest(reason), o.version());
        }
    }
}
