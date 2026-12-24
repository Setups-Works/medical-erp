package com.setupsworks.marunthagam.modules.party.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.party.api.CreditCustomers;
import com.setupsworks.marunthagam.modules.party.repository.CreditStore;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CreditCustomers} over {@link CreditStore}. No permission check: reporting does that. */
@Service
class CreditCustomerSource implements CreditCustomers {

    private final CreditStore store;
    private final CreditProperties properties;

    CreditCustomerSource(CreditStore store, CreditProperties properties) {
        this.store = store;
        this.properties = properties;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Customer> search(UUID tenantId, String search) {
        return store.customers(tenantId, search).stream().map(CreditCustomerSource::view).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Optional<Customer> find(UUID tenantId, UUID customerId) {
        return store.customer(tenantId, customerId).map(CreditCustomerSource::view);
    }

    private static Customer view(CreditStore.Customer c) {
        var e = c.effective();
        return new Customer(c.id(), c.code(), c.name(), c.type(), e.limit(), e.days(), c.version(),
                c.openingBalance(), c.openingSide(), c.creditLimit(), c.creditDays(), e.limitSource(),
                e.daysSource(), c.groupName(), c.maxOpenBills(), c.maxBillAgeDays());
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, LiveOverride> activeOverrides(UUID tenantId, Collection<UUID> customerIds) {
        return store.live(tenantId, customerIds).entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
                e -> new LiveOverride(e.getValue().id(), e.getValue().amount(), e.getValue().validUntil(),
                        e.getValue().reason(), e.getValue().grantedAt())));
    }

    @Override
    public Limits limits() {
        return new Limits(properties.maxLimit(), properties.maxDays(), properties.overrideMaxHours());
    }
}
