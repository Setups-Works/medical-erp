package com.setupsworks.marunthagam.modules.party.mapper;

import com.setupsworks.marunthagam.modules.integrations.api.GstinVerifier.GstinDetails;
import com.setupsworks.marunthagam.modules.party.dto.response.GstinVerificationResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface GstinVerificationMapper {

    @Mapping(target = "gstin", source = "gstin")
    @Mapping(target = "stateCode", source = "stateCode")
    @Mapping(target = "address", source = "details.address")
    GstinVerificationResponse toResponse(String gstin, String stateCode, String pan, GstinDetails details);
}
