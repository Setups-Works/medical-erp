package com.setupsworks.marunthagam.modules.inventory.mapper;

import com.setupsworks.marunthagam.modules.inventory.dto.response.MovementEntryResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.MovementQueries.Row;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface MovementMapper {

    @Mapping(target = "qtyChange", qualifiedByName = "four")
    MovementEntryResponse toEntry(Row row);
}
