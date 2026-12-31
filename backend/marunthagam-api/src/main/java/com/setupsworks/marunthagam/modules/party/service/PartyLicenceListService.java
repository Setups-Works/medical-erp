package com.setupsworks.marunthagam.modules.party.service;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.party.api.PartyLicences;
import com.setupsworks.marunthagam.modules.party.repository.PartyLicenceRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyLicenceSpecifications;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PartyLicences}. Inactive (and so merged) parties are left out. */
@Service
class PartyLicenceListService implements PartyLicences {

    private final PartyLicenceRepository licences;
    private final LookupLists lookups;

    PartyLicenceListService(PartyLicenceRepository licences, LookupLists lookups) {
        this.licences = licences;
        this.lookups = lookups;
    }

    @Override
    @Transactional(readOnly = true)
    public Page page(UUID tenantId, String like, LocalDate endsFrom, LocalDate endsTo, int offset, int limit) {
        Map<String, String> kinds = lookups.options("party_licence_kind").stream()
                .collect(Collectors.toMap(LookupItem::code, LookupItem::label));
        var found = licences.findAll(PartyLicenceSpecifications.ofActiveParties(tenantId, like, endsFrom, endsTo),
                PageRequest.of(offset / limit, limit));
        return new Page(found.map(l -> new PartyLicence(l.getId(), l.getParty().getId(), l.getParty().getName(),
                l.getParty().getType().name(), l.getKind(), kinds.getOrDefault(l.getKind(), l.getKind()), l.getForm(),
                l.getNumber(), l.getValidFrom(), l.getValidTo())).getContent(), found.getTotalElements());
    }
}
