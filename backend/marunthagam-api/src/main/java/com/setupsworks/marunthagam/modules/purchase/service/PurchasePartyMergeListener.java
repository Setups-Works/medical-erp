package com.setupsworks.marunthagam.modules.purchase.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.party.api.PartiesMerged;
import com.setupsworks.marunthagam.modules.party.api.PartyLinkCounter;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchasePartyLinkRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierOfferListRepository;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Party merge (PTY-31): when a supplier is merged away, its purchase invoices, orders, goods receipts and price list
 * move to the survivor in the merge's own transaction. Posted invoices keep their snapshots; only the link changes.
 * Stops the merge if both suppliers booked the same supplier invoice number in one financial year.
 */
@Component
class PurchasePartyMergeListener implements PartyLinkCounter {

    private final PurchasePartyLinkRepository links;
    private final SupplierOfferListRepository offers;

    PurchasePartyMergeListener(PurchasePartyLinkRepository links, SupplierOfferListRepository offers) {
        this.links = links;
        this.offers = offers;
    }

    @EventListener
    void on(PartiesMerged e) {
        if (!"SUPPLIER".equals(e.kind())) {
            return;
        }
        if (links.countClashingInvoiceNumbers(e.tenantId(), e.keepId(), e.mergedId()) > 0) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PARTY_MERGE_DOCUMENT_CLASH",
                    "Both suppliers have a purchase invoice with the same supplier invoice number in the same financial "
                            + "year. Check for a double entry before merging them.");
        }
        e.moved("purchase_invoice", "Purchase invoices", links.repointInvoices(e.tenantId(), e.keepId(), e.mergedId()));
        e.moved("purchase_order", "Purchase orders", links.repointOrders(e.tenantId(), e.keepId(), e.mergedId()));
        e.moved("goods_receipt", "Goods receipts", links.repointReceipts(e.tenantId(), e.keepId(), e.mergedId()));
        e.moved("supplier_item_rate", "Supplier prices", links.repointRates(e.tenantId(), e.keepId(), e.mergedId()));
        e.moved("supplier_offer_list", "Distributor price lists", offers.repointSupplier(e.tenantId(), e.keepId(), e.mergedId()));
    }

    @Override
    public List<Link> count(UUID tenantId, UUID partyId) {
        return List.of(new Link("purchase_invoice", "Purchase invoices", links.countInvoices(tenantId, partyId), true),
                new Link("purchase_order", "Purchase orders", links.countOrders(tenantId, partyId), true),
                new Link("goods_receipt", "Goods receipts", links.countReceipts(tenantId, partyId), true),
                new Link("supplier_item_rate", "Supplier prices", links.countRates(tenantId, partyId), true),
                new Link("supplier_offer_list", "Distributor price lists", offers.countByTenantIdAndSupplierId(tenantId, partyId), true));
    }
}
