package com.setupsworks.marunthagam.modules.party.mapper;

import com.setupsworks.marunthagam.modules.party.domain.PartyRegistration;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyCreateRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyRegistrationDetailResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyRegistrationSummaryResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** {@code statusNow}: the stored status, or EXPIRED once the link's time is over. */
@Mapper
public interface PartyRegistrationMapper {

    @Mapping(target = "status", source = "statusNow")
    PartyRegistrationSummaryResponse toSummary(PartyRegistration link, String statusNow);

    @Mapping(target = "status", source = "statusNow")
    @Mapping(target = "submitted", source = "form")
    @Mapping(target = "id", source = "link.id")
    @Mapping(target = "kind", source = "link.kind")
    PartyRegistrationDetailResponse toDetail(PartyRegistration link, String statusNow, PartyCreateRequest form);
}
