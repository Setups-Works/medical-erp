package com.setupsworks.marunthagam.modules.party.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PartyDirectory;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class PartyDirectoryService implements PartyDirectory {

    private final PartyRepository parties;

    PartyDirectoryService(PartyRepository parties) {
        this.parties = parties;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PartyName> all(UUID tenantId) {
        return parties.findLines(tenantId, PartyType.DOCTOR).stream()
                .map(p -> new PartyName(p.getId(), p.getType() == PartyType.SUPPLIER, p.getCode(), p.getName())).toList();
    }
}
