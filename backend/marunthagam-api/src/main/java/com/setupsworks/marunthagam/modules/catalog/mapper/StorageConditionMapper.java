package com.setupsworks.marunthagam.modules.catalog.mapper;

import com.setupsworks.marunthagam.modules.catalog.domain.StorageCondition;
import com.setupsworks.marunthagam.modules.catalog.dto.response.StorageConditionResponse;

import org.mapstruct.Mapper;

@Mapper
public interface StorageConditionMapper {

    StorageConditionResponse toResponse(StorageCondition condition);
}
