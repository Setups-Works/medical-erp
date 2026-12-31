package com.setupsworks.marunthagam.modules.party.mapper;

import com.setupsworks.marunthagam.modules.party.domain.RegistrationType;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyOptionsResponse;

import org.mapstruct.Mapper;

@Mapper
public interface PartyOptionsMapper {

    PartyOptionsResponse.RegistrationOption toOption(RegistrationType type);
}
