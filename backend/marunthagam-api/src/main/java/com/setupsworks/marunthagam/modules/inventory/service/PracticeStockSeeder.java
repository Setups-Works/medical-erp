package com.setupsworks.marunthagam.modules.inventory.service;

import com.setupsworks.marunthagam.modules.inventory.repository.OpeningStockStore;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeSeeder;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Opening stock of a practice company (AUT-12): one batch per sample medicine, through the stock ledger. */
@Component
@Order(40)
class PracticeStockSeeder implements PracticeSeeder {

    private final OpeningStockStore stock;

    PracticeStockSeeder(OpeningStockStore stock) {
        this.stock = stock;
    }

    @Override
    public void seed(Company c) {
        for (Item i : c.items()) {
            stock.insertOpening(c.tenantId(), c.branchId(), i.id(), i.batchNo(), i.expiry(), i.mrp(), i.purchaseRate(),
                    i.purchaseRate(), i.openingQty(), c.by(), c.now());
        }
    }
}
