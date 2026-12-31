package com.setupsworks.marunthagam.modules.sales.service;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SellerTax;
import com.setupsworks.marunthagam.modules.sales.repository.SaleBranchRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeCompanies;

import org.springframework.stereotype.Component;

/** Whether a branch's bills carry GST. The practice company has no GSTIN but bills with GST, since that is what it teaches. */
@Component
class SellerTaxes {

    private final SaleBranchRepository branches;
    private final PracticeCompanies practice;

    SellerTaxes(SaleBranchRepository branches, PracticeCompanies practice) {
        this.branches = branches;
        this.practice = practice;
    }

    SellerTax ofBranch(UUID tenantId, UUID branchId) {
        SellerTax found = branches.findTaxRule(tenantId, branchId)
                .map(r -> new SellerTax(r.getChargesTax(), "COMPOSITION".equals(r.getRegistrationType()) && !r.getChargesTax()))
                .orElse(new SellerTax(true, false));
        return found.chargesTax() || !practice.isPractice(tenantId) ? found : new SellerTax(true, false);
    }
}
