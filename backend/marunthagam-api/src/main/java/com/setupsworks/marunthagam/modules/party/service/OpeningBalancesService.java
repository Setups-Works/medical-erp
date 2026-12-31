package com.setupsworks.marunthagam.modules.party.service;

import java.math.BigDecimal;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.OpeningBalances;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository.OpeningSums;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link OpeningBalances} over {@code party}. */
@Service
class OpeningBalancesService implements OpeningBalances {

    private final PartyRepository parties;

    OpeningBalancesService(PartyRepository parties) {
        this.parties = parties;
    }

    @Override
    @Transactional(readOnly = true)
    public OpeningTotals openingTotals(UUID tenantId) {
        OpeningSums sums = parties.openingSums(tenantId);
        return new OpeningTotals(orZero(sums.getDebit()), orZero(sums.getCredit()));
    }

    private static BigDecimal orZero(BigDecimal sum) {
        return sum == null ? BigDecimal.ZERO : sum;
    }
}
