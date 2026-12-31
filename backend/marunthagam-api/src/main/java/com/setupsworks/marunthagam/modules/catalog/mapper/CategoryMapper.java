package com.setupsworks.marunthagam.modules.catalog.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.catalog.domain.Category;
import com.setupsworks.marunthagam.modules.catalog.dto.response.CategoryResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface CategoryMapper {

    @Mapping(target = "parentId", source = "parent.id")
    @Mapping(target = "parentName", source = "parent.name")
    CategoryResponse toResponse(Category category);

    /** Percentages are decimal text in JSON. */
    default String percent(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }
}
