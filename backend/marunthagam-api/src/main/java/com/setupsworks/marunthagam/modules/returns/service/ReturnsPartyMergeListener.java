package com.setupsworks.marunthagam.modules.returns.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PartiesMerged;
import com.setupsworks.marunthagam.modules.party.api.PartyLinkCounter;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnsPartyLinkStore;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Party merge (PTY-31): when a party is merged away, its purchase returns, debit notes, supplier claims (suppliers)
 * or sales returns and credit notes (customers, retailers) move to the survivor in the merge's own transaction.
 * Posted documents keep their snapshots; only the link changes.
 */
@Component
class ReturnsPartyMergeListener implements PartyLinkCounter {

    private final ReturnsPartyLinkStore store;

    ReturnsPartyMergeListener(ReturnsPartyLinkStore store) {
        this.store = store;
    }

    @EventListener
    void on(PartiesMerged e) {
        if ("SUPPLIER".equals(e.kind())) {
            int[] n = store.repointPurchaseReturnsAndDebitNotes(e.tenantId(), e.keepId(), e.mergedId());
            e.moved("purchase_return", "Purchase returns", n[0]);
            e.moved("purchase_debit_note", "Debit notes", n[1]);
            e.moved("supplier_claim", "Supplier claims", store.repointClaims(e.tenantId(), e.keepId(), e.mergedId()));
        } else {
            e.moved("sales_return", "Sales returns", store.repointSalesReturns(e.tenantId(), e.keepId(), e.mergedId()));
            e.moved("customer_claim", "Customer claims", store.repointCustomerClaims(e.tenantId(), e.keepId(), e.mergedId()));
            e.moved("sales_credit_note", "Credit notes", store.repointCreditNotes(e.tenantId(), e.keepId(), e.mergedId()));
        }
    }

    @Override
    public List<Link> count(UUID tenantId, UUID partyId) {
        return List.of(new Link("purchase_return", "Purchase returns", store.countPurchaseReturns(tenantId, partyId), true),
                new Link("purchase_debit_note", "Debit notes", store.countDebitNotes(tenantId, partyId), true),
                new Link("supplier_claim", "Supplier claims", store.countClaims(tenantId, partyId), true),
                new Link("sales_return", "Sales returns", store.countSalesReturns(tenantId, partyId), true),
                new Link("customer_claim", "Customer claims", store.countCustomerClaims(tenantId, partyId), true),
                new Link("sales_credit_note", "Credit notes", store.countCreditNotes(tenantId, partyId), true));
    }
}
