package com.setupsworks.marunthagam.modules.party.service;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PartyDiscounts;
import com.setupsworks.marunthagam.modules.party.domain.CustomerGroup;
import com.setupsworks.marunthagam.modules.party.domain.DiscountDefaults;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PartyDiscounts} from the party's own values, else (for the trade discount) its customer group's. */
@Service
class PartyDiscountsService implements PartyDiscounts {

    private final PartyRepository parties;

    PartyDiscountsService(PartyRepository parties) {
        this.parties = parties;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Defaults> of(UUID tenantId, UUID partyId) {
        return parties.findByTenantIdAndId(tenantId, partyId).filter(p -> p.getType() != PartyType.DOCTOR)
                .map(PartyDiscountsService::defaults);
    }

    private static Defaults defaults(Party party) {
        DiscountDefaults own = party.discounts();
        CustomerGroup group = party.getGroup();
        return new Defaults(own.discountPct() != null || group == null ? own.discountPct() : group.getDiscountPct(),
                own.cashDiscountPct(), own.specialDiscountPct(),
                minimum(own.maxDiscountPct(), group == null ? null : group.getMaxDiscountPct()));
    }

    private static BigDecimal minimum(BigDecimal first, BigDecimal second) {
        return first == null ? second : second == null || first.compareTo(second) <= 0 ? first : second;
    }
}
