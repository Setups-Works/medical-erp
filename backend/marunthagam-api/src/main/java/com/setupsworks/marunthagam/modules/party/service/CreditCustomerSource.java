package com.setupsworks.marunthagam.modules.party.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.party.api.CreditCustomers;
import com.setupsworks.marunthagam.modules.party.domain.CreditOverride;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.mapper.CreditMapper;
import com.setupsworks.marunthagam.modules.party.repository.CreditOverrideRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CreditCustomers}. No permission check: reporting does that. */
@Service
class CreditCustomerSource implements CreditCustomers {

    private final PartyRepository parties;
    private final CreditOverrideRepository overrides;
    private final CreditMapper mapper;
    private final CreditProperties properties;

    CreditCustomerSource(PartyRepository parties, CreditOverrideRepository overrides, CreditMapper mapper,
            CreditProperties properties) {
        this.parties = parties;
        this.overrides = overrides;
        this.mapper = mapper;
        this.properties = properties;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Customer> search(UUID tenantId, String search) {
        return parties.findCreditCustomers(tenantId, Set.of(PartyType.CUSTOMER, PartyType.RETAILER),
                search == null ? "%" : SearchText.contains(search)).stream().map(mapper::toCreditCustomer).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Customer> find(UUID tenantId, UUID customerId) {
        return parties.findCustomer(tenantId, customerId).map(mapper::toCreditCustomer);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, LiveOverride> activeOverrides(UUID tenantId, Collection<UUID> customerIds) {
        return customerIds.isEmpty() ? Map.of()
                : overrides.findLive(tenantId, customerIds, overrides.databaseNow()).stream()
                        .collect(Collectors.toMap(CreditOverride::getPartyId, mapper::toLive));
    }

    @Override
    public Limits limits() {
        return new Limits(properties.maxLimit(), properties.maxDays(), properties.overrideMaxHours());
    }
}
