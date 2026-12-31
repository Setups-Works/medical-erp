package com.setupsworks.marunthagam.modules.payment.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PartyLinkCounter;
import com.setupsworks.marunthagam.modules.payment.repository.SupplierBankAccountRepository;

import org.springframework.stereotype.Component;

/**
 * Party merge (PTY-31): a supplier's bank account is NOT moved. Paying a different account than the one the owner
 * set up for that supplier is a fraud risk, and the sealed account number is bound to the supplier id. It stays on
 * the merged record; the survivor's own account (or none) is what payments use. This only tells the preview.
 */
@Component
class PaymentPartyMergeListener implements PartyLinkCounter {

    private final SupplierBankAccountRepository accounts;

    PaymentPartyMergeListener(SupplierBankAccountRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    public List<Link> count(UUID tenantId, UUID partyId) {
        return List.of(new Link("party_bank_account", "Bank account (stays on the merged record)",
                accounts.countByTenantIdAndSupplierId(tenantId, partyId), false));
    }
}
