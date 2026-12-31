package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.party.api.CustomerDues;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** What a customer owes, from the same figures as the credit limit list. */
@Component
class CustomerDuesSource implements CustomerDues {

    private final CreditListService credit;

    CustomerDuesSource(CreditListService credit) {
        this.credit = credit;
    }

    @Override
    @Transactional(readOnly = true)
    public Dues of(UUID tenantId, UUID customerId) {
        return credit.figuresOf(tenantId, customerId)
                .map(CustomerDuesSource::dues)
                .orElse(new Dues(BigDecimal.ZERO, BigDecimal.ZERO, 0, null, null));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Dues> ofAll(UUID tenantId) {
        return credit.allFigures(tenantId).stream().collect(Collectors.toMap(f -> f.customer().id(), CustomerDuesSource::dues));
    }

    private static Dues dues(CreditListService.Figures f) {
        return new Dues(f.outstanding(), f.overdue(), f.openBills(), f.oldestAge(), f.averagePaymentDays());
    }
}
