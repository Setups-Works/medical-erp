package com.setupsworks.marunthagam.modules.party.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.OpeningBills;
import com.setupsworks.marunthagam.modules.party.repository.OpeningBillRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link OpeningBills} over {@code party_opening_bill}. No permission check. */
@Service
class OpeningBillsService implements OpeningBills {

    private final OpeningBillRepository bills;

    OpeningBillsService(OpeningBillRepository bills) {
        this.bills = bills;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Bill> list(UUID tenantId, UUID partyId) {
        return bills.findOfParty(tenantId, partyId).stream().map(b -> new Bill(b.getId(), b.getBillNo(),
                b.getBillDate(), b.getDueDate(), b.getAmount())).toList();
    }
}
