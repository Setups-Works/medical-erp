package com.setupsworks.marunthagam.modules.catalog.mapper;

import com.setupsworks.marunthagam.modules.catalog.domain.Unit;
import com.setupsworks.marunthagam.modules.catalog.dto.response.UnitResponse;

import org.mapstruct.Mapper;

@Mapper
public interface UnitMapper {

    UnitResponse toResponse(Unit unit);
}
