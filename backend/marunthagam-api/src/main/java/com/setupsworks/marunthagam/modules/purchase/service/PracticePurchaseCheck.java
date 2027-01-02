package com.setupsworks.marunthagam.modules.purchase.service;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseHistoryRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeCheck;

import org.springframework.stereotype.Component;

/** Practice tour (AUT-12): the first purchase was posted. */
@Component
class PracticePurchaseCheck implements PracticeCheck {

    private final PurchaseHistoryRepository purchases;

    PracticePurchaseCheck(PurchaseHistoryRepository purchases) {
        this.purchases = purchases;
    }

    @Override
    public String step() {
        return "PURCHASE";
    }

    @Override
    public Optional<Instant> doneAt(UUID practiceTenantId) {
        return purchases.findFirstPosted(practiceTenantId);
    }
}
