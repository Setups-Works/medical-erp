package com.setupsworks.marunthagam.modules.accounting.mapper;

import com.setupsworks.marunthagam.modules.accounting.domain.ZohoConnection;
import com.setupsworks.marunthagam.modules.accounting.dto.response.ZohoStatusResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface ZohoMapper {

    @Mapping(target = "connected", constant = "true")
    ZohoStatusResponse toStatus(ZohoConnection connection, long synced);
}
