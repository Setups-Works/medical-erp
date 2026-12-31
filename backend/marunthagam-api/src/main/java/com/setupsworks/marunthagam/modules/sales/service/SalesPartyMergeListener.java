package com.setupsworks.marunthagam.modules.sales.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PartiesMerged;
import com.setupsworks.marunthagam.modules.party.api.PartyLinkCounter;
import com.setupsworks.marunthagam.modules.sales.repository.SalesPartyLinkStore;
import com.setupsworks.marunthagam.modules.sales.repository.SubStockistRepository;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Party merge (PTY-31): when a customer or retailer is merged away, its sales invoices, held bills and route /
 * salesman setup move to the survivor in the merge's own transaction. A posted invoice keeps its customer snapshots;
 * only the link changes.
 */
@Component
class SalesPartyMergeListener implements PartyLinkCounter {

    private final SalesPartyLinkStore store;
    private final SubStockistRepository subStockists;

    SalesPartyMergeListener(SalesPartyLinkStore store, SubStockistRepository subStockists) {
        this.store = store;
        this.subStockists = subStockists;
    }

    @EventListener
    void on(PartiesMerged e) {
        if ("SUPPLIER".equals(e.kind())) {
            return;
        }
        e.moved("sales_invoice", "Sales invoices", store.repointInvoices(e.tenantId(), e.keepId(), e.mergedId()));
        e.moved("gift_voucher", "Gift vouchers", store.repointVouchers(e.tenantId(), e.keepId(), e.mergedId()));
        e.moved("held_bill", "Held bills", store.repointHeldBills(e.tenantId(), e.keepId(), e.mergedId()));
        e.moved("customer_sales_setup", "Route and salesman", store.repointSetup(e.tenantId(), e.keepId(), e.mergedId()));
        e.moved("sub_stockist", "Sub-stockist", subStockists.repointParty(e.tenantId(), e.keepId(), e.mergedId()));
    }

    @Override
    public List<Link> count(UUID tenantId, UUID partyId) {
        return List.of(new Link("sales_invoice", "Sales invoices", store.countInvoices(tenantId, partyId), true),
                new Link("gift_voucher", "Gift vouchers", store.countVouchers(tenantId, partyId), true),
                new Link("held_bill", "Held bills", store.countHeldBills(tenantId, partyId), true),
                new Link("customer_sales_setup", "Route and salesman", store.countSetups(tenantId, partyId), true),
                new Link("sub_stockist", "Sub-stockist", subStockists.countByTenantIdAndParty_Id(tenantId, partyId), true));
    }
}
