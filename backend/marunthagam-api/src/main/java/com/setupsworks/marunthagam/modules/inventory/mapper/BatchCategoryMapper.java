package com.setupsworks.marunthagam.modules.inventory.mapper;

import com.setupsworks.marunthagam.modules.inventory.domain.BatchCategory;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchCategoryCountsResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchCategoryResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchCategoryQueries.Counts;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchCategoryQueries.Row;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface BatchCategoryMapper {

    BatchCategoryResponse toResponse(Row row);

    BatchCategoryResponse toResponse(BatchCategory category);

    @Mapping(target = "activeCount", source = "active")
    @Mapping(target = "inactiveCount", source = "inactive")
    BatchCategoryCountsResponse toCounts(Counts counts);
}
