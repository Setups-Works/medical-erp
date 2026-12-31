package com.setupsworks.marunthagam.modules.party.mapper;

import java.math.BigDecimal;
import java.util.List;

import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyInterestResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface PartyInterestMapper {

    @Mapping(target = "partyId", source = "party.id")
    @Mapping(target = "ratePct", source = "party.interestPct")
    @Mapping(target = "basis", source = "party.interestBasis")
    @Mapping(target = "version", source = "party.version")
    PartyInterestResponse toResponse(Party party, boolean enabled, String basisLabel, List<LookupItem> bases);

    /** Without trailing zeros: 18, not 18.0000. */
    default String rate(BigDecimal pct) {
        return pct == null ? null : pct.stripTrailingZeros().toPlainString();
    }
}
