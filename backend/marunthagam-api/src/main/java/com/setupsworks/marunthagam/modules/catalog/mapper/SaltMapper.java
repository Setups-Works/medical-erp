package com.setupsworks.marunthagam.modules.catalog.mapper;

import com.setupsworks.marunthagam.modules.catalog.domain.Salt;
import com.setupsworks.marunthagam.modules.catalog.dto.response.SaltOptionsResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.SaltResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;

import org.mapstruct.Mapper;

@Mapper
public interface SaltMapper {

    SaltResponse toResponse(Salt salt);

    SaltOptionsResponse.StrengthUnit toUnit(LookupLists.LookupItem option);
}
