package com.setupsworks.marunthagam.modules.trade.service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.api.ItemsMerged;
import com.setupsworks.marunthagam.modules.party.api.PartiesMerged;
import com.setupsworks.marunthagam.modules.party.api.PartyLinkCounter;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseOrderCancelling;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseOrderEditing;
import com.setupsworks.marunthagam.modules.sales.api.SalesOrderAnswered;
import com.setupsworks.marunthagam.modules.trade.repository.PortalAccessStore;
import com.setupsworks.marunthagam.modules.trade.repository.TradeConnectionStore;
import com.setupsworks.marunthagam.modules.trade.repository.TradeItemMapStore;
import com.setupsworks.marunthagam.modules.trade.repository.TradeOrderStore;

/** Keeps the shared rows right when either business changes its own records, inside that change's transaction. */
@Component
class TradeOrderEvents implements PartyLinkCounter {

    private final TradeOrderStore orders;
    private final TradeConnectionStore connections;
    private final TradeItemMapStore maps;
    private final PortalAccessStore portal;
    private final Clock clock;

    TradeOrderEvents(TradeOrderStore orders, TradeConnectionStore connections, TradeItemMapStore maps,
            PortalAccessStore portal, Clock clock) {
        this.orders = orders;
        this.connections = connections;
        this.maps = maps;
        this.portal = portal;
        this.clock = clock;
    }

    /** As the distributor: its sales order was confirmed or cancelled, and the retailer sees that. */
    @EventListener
    void on(SalesOrderAnswered e) {
        orders.answered(e.tenantId(), e.orderId(), e.confirmed(), e.reason(), clock.instant());
    }

    /** As the retailer: a purchase order the distributor already has can't quietly disappear here. */
    @EventListener
    void on(PurchaseOrderCancelling e) {
        TradeOrderStore.Row o = orders.findByPurchaseOrder(e.tenantId(), e.orderId()).orElse(null);
        if (o == null) {
            return;
        }
        boolean waiting = "WAITING".equals(o.status())
                && orders.withdrawn(o.id(), "WAITING", "Purchase order cancelled", clock.instant());
        if (!waiting && List.of("WAITING", "SENT", "ACCEPTED").contains(o.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TRADE_ORDER_WITHDRAW_FIRST", o.distributorName()
                    + " already has this order. Withdraw it under Distributor orders; if they confirmed it, ask them to cancel it.");
        }
    }

    /** As the retailer: the online order keeps what was agreed, so its purchase order can't drift away from it. */
    @EventListener
    void on(PurchaseOrderEditing e) {
        orders.findByPurchaseOrder(e.tenantId(), e.orderId())
                .filter(o -> List.of("WAITING", "SENT", "ACCEPTED").contains(o.status()))
                .ifPresent(o -> {
                    throw new MarunthagamException(HttpStatus.CONFLICT, "TRADE_ORDER_NOT_EDITABLE", "This order was placed online with "
                            + o.distributorName() + ". Withdraw it under Distributor orders and order again.");
                });
    }

    @EventListener
    void on(PartiesMerged e) {
        e.moved("trade_connection", "Online ordering links", "SUPPLIER".equals(e.kind())
                ? connections.repointSupplier(e.tenantId(), e.keepId(), e.mergedId())
                : connections.repointCustomer(e.tenantId(), e.keepId(), e.mergedId()));
        // A customer has one open portal access: the kept customer's own wins.
        if (portal.openFor(e.tenantId(), e.keepId()).isPresent()) {
            portal.openFor(e.tenantId(), e.mergedId()).ifPresent(a -> portal.end(e.tenantId(), a.id(), null, clock.instant()));
        }
        e.moved("portal_access", "Retailer portal access", portal.repointCustomer(e.tenantId(), e.keepId(), e.mergedId()));
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    void on(ItemsMerged e) {
        maps.repointItem(e.tenantId(), e.keepId(), e.mergedId());
    }

    @Override
    public List<Link> count(UUID tenantId, UUID partyId) {
        return List.of(new Link("trade_connection", "Online ordering links", connections.countParty(tenantId, partyId), true),
                new Link("portal_access", "Retailer portal access", portal.countCustomer(tenantId, partyId), true));
    }
}
