package com.setupsworks.marunthagam.modules.party.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyTaxResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface PartyTaxMapper {

    /** {@code pan}: opened, and masked when it has to be, by the service. */
    @Mapping(target = "partyId", source = "party.id")
    @Mapping(target = "partyType", source = "party.type")
    @Mapping(target = "pan", source = "pan")
    @Mapping(target = "hasUdyamCertificate", expression = "java(party.getUdyamFileId() != null)")
    PartyTaxResponse toResponse(Party party, String pan, int msmeMaxDays, List<LookupItem> tdsSections,
            List<LookupItem> msmeCategories);
}
