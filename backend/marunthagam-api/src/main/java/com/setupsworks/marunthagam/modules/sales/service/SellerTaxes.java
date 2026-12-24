package com.setupsworks.marunthagam.modules.sales.service;

import java.util.UUID;
import org.springframework.stereotype.Component;
import com.setupsworks.marunthagam.modules.sales.repository.SellerTaxStore;
import com.setupsworks.marunthagam.modules.sales.repository.SellerTaxStore.SellerTax;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeCompanies;

/** Whether a branch's bills carry GST. The practice company has no GSTIN but bills with GST, since that is what it teaches. */
@Component
class SellerTaxes {

    private final SellerTaxStore store;
    private final PracticeCompanies practice;

    SellerTaxes(SellerTaxStore store, PracticeCompanies practice) {
        this.store = store;
        this.practice = practice;
    }

    SellerTax ofBranch(UUID tenantId, UUID branchId) {
        SellerTax found = store.ofBranch(tenantId, branchId);
        return found.chargesTax() || !practice.isPractice(tenantId) ? found : new SellerTax(true, false);
    }
}
