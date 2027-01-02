package com.setupsworks.marunthagam.modules.inventory.mapper;

import com.setupsworks.marunthagam.modules.inventory.dto.response.CategoryStockResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.StockByCategoryQueries.Row;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface StockByCategoryMapper {

    @Mapping(target = "qty", qualifiedByName = "four")
    @Mapping(target = "value", qualifiedByName = "four")
    CategoryStockResponse toRow(Row row);
}
