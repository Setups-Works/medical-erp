package com.setupsworks.marunthagam.modules.purchase.service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.PurchaseRates;
import com.setupsworks.marunthagam.modules.purchase.mapper.PurchaseHistoryMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseHistoryRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseScope;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PurchaseRates} over posted purchase lines. No permission check: the caller's module does that. */
@Service
@Transactional(readOnly = true)
class PurchaseRatesService implements PurchaseRates {

    private final PurchaseHistoryRepository purchases;
    private final PurchaseHistoryMapper mapper;

    PurchaseRatesService(PurchaseHistoryRepository purchases, PurchaseHistoryMapper mapper) {
        this.purchases = purchases;
        this.mapper = mapper;
    }

    @Override
    public Map<UUID, Bought> bought(UUID tenantId, UUID branchId, LocalDate from, LocalDate to, Collection<UUID> itemIds) {
        Map<UUID, Bought> result = new LinkedHashMap<>();
        if (!itemIds.isEmpty()) {
            purchases.findBought(PurchaseScope.posted(tenantId, null, branchId, from, to), itemIds)
                    .forEach(r -> result.put(r.getItemId(), mapper.toBought(r)));
        }
        return result;
    }
}
