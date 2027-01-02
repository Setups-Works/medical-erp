package com.setupsworks.marunthagam.modules.inventory.mapper;

import com.setupsworks.marunthagam.modules.inventory.dto.response.ValuationLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ValuationTotalsResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.ValuationQueries.Group;
import com.setupsworks.marunthagam.modules.inventory.repository.ValuationQueries.Totals;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface ValuationMapper {

    @Mapping(target = "qty", qualifiedByName = "four")
    @Mapping(target = "value", qualifiedByName = "four")
    ValuationLineResponse toLine(Group group);

    @Mapping(target = "qty", qualifiedByName = "four")
    @Mapping(target = "value", qualifiedByName = "four")
    ValuationTotalsResponse toTotals(Totals totals);
}
