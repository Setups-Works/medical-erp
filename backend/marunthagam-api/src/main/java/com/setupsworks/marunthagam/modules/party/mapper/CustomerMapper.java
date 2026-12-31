package com.setupsworks.marunthagam.modules.party.mapper;

import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.dto.response.CustomerDetailResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CustomerSummaryResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyProfileResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface CustomerMapper {

    CustomerSummaryResponse toSummary(Party party);

    /** {@code replacement}: the party this one was merged into, or null. */
    @Mapping(target = "id", source = "party.id")
    @Mapping(target = "type", source = "party.type")
    @Mapping(target = "code", source = "party.code")
    @Mapping(target = "name", source = "party.name")
    @Mapping(target = "printName", source = "party.printName")
    @Mapping(target = "gstin", source = "party.gstin")
    @Mapping(target = "stateCode", source = "party.stateCode")
    @Mapping(target = "phone", source = "party.phone")
    @Mapping(target = "creditDays", source = "party.creditDays")
    @Mapping(target = "active", source = "party.active")
    @Mapping(target = "createdAt", source = "party.createdAt")
    @Mapping(target = "updatedAt", source = "party.updatedAt")
    @Mapping(target = "version", source = "party.version")
    @Mapping(target = "mergedIntoId", source = "replacement.id")
    @Mapping(target = "mergedIntoName", source = "replacement.name")
    CustomerDetailResponse toDetail(Party party, String stateName, PartyProfileResponse profile, Party replacement);
}
