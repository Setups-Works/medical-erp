package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.sales.domain.GspConnection;
import com.setupsworks.marunthagam.modules.sales.dto.response.GspConnectionResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface GspConnectionMapper {

    @Mapping(target = "connected", constant = "true")
    GspConnectionResponse toResponse(GspConnection connection);
}
