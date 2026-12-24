package com.setupsworks.marunthagam.modules.party.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PartyDiscounts;
import com.setupsworks.marunthagam.modules.party.repository.PartyGroupStore;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PartyDiscounts} from the party's own values, else (for the trade discount) its customer group's. */
@Service
class PartyDiscountsService implements PartyDiscounts {

    private final PartyGroupStore store;

    PartyDiscountsService(PartyGroupStore store) {
        this.store = store;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Defaults> of(UUID tenantId, UUID partyId) {
        return store.terms(tenantId, partyId).filter(t -> !"DOCTOR".equals(t.partyType()))
                .map(t -> new Defaults(t.discountPct() != null ? t.discountPct() : t.groupDiscountPct(),
                        t.cashDiscountPct(), t.specialDiscountPct(), minimum(t.maxDiscountPct(),
                                t.groupMaxDiscountPct())));
    }

    private static java.math.BigDecimal minimum(java.math.BigDecimal first, java.math.BigDecimal second) {
        return first == null ? second : second == null || first.compareTo(second) <= 0 ? first : second;
    }
}
