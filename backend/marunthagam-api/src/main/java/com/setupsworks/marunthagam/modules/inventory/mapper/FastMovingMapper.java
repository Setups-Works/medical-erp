package com.setupsworks.marunthagam.modules.inventory.mapper;

import com.setupsworks.marunthagam.modules.inventory.dto.response.FastMovingClassTotalResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.FastMovingFlowResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.FastMovingRowResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.FastMovingQueries.ClassTotal;
import com.setupsworks.marunthagam.modules.inventory.repository.FastMovingQueries.Flow;
import com.setupsworks.marunthagam.modules.inventory.repository.FastMovingQueries.Row;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface FastMovingMapper {

    @Mapping(target = "soldQty", qualifiedByName = "plain")
    @Mapping(target = "soldValue", qualifiedByName = "two")
    @Mapping(target = "share", qualifiedByName = "one")
    @Mapping(target = "cumulativeShare", qualifiedByName = "one")
    @Mapping(target = "opening", qualifiedByName = "plain")
    @Mapping(target = "in", qualifiedByName = "plain")
    @Mapping(target = "out", qualifiedByName = "plain")
    @Mapping(target = "closing", qualifiedByName = "plain")
    FastMovingRowResponse toRow(Row row);

    @Mapping(target = "value", source = "value")
    FastMovingClassTotalResponse toClassTotal(ClassTotal total, String value);

    @Mapping(target = "openingValue", qualifiedByName = "two")
    @Mapping(target = "inValue", qualifiedByName = "two")
    @Mapping(target = "outValue", qualifiedByName = "two")
    @Mapping(target = "closingValue", qualifiedByName = "two")
    FastMovingFlowResponse toFlow(Flow flow);
}
