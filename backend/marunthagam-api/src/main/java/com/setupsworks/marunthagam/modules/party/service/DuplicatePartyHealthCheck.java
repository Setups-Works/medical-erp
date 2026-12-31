package com.setupsworks.marunthagam.modules.party.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository.DuplicateParties;
import com.setupsworks.marunthagam.modules.tenancy.api.DataHealthCheck;

import org.springframework.stereotype.Component;

/** Possible duplicate parties (ADM-14). Read only. */
@Component
class DuplicatePartyHealthCheck implements DataHealthCheck {

    private final PartyRepository parties;

    DuplicatePartyHealthCheck(PartyRepository parties) {
        this.parties = parties;
    }

    @Override
    public String code() {
        return "DUPLICATE_PARTY";
    }

    @Override
    public String title() {
        return "Possible duplicate parties";
    }

    @Override
    public int order() {
        return 40;
    }

    @Override
    public Found run(UUID tenantId, int limit) {
        List<DuplicateParties> found = parties.findDuplicates(tenantId, limit);
        return new Found(found.isEmpty() ? 0 : found.getFirst().getTotal(), found.stream().map(d -> new Finding(
                d.getNames(), d.getCopies() + " with the same " + d.getKind(), "/masters/parties/merge/")).toList());
    }
}
