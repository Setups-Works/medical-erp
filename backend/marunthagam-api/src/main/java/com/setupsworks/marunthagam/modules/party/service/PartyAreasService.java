package com.setupsworks.marunthagam.modules.party.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PartyAreas;
import com.setupsworks.marunthagam.modules.party.repository.PartyAddressRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PartyAreas}: the city of each party's first recorded address. */
@Service
class PartyAreasService implements PartyAreas {

    private final PartyAddressRepository addresses;

    PartyAreasService(PartyAddressRepository addresses) {
        this.addresses = addresses;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, String> cities(UUID tenantId) {
        Map<UUID, String> result = new LinkedHashMap<>();
        addresses.firstCities(tenantId).forEach(c -> result.put(c.getPartyId(), c.getCity()));
        return result;
    }
}
