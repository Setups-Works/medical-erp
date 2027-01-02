package com.setupsworks.marunthagam.modules.inventory.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.setupsworks.marunthagam.modules.inventory.dto.response.NonMovingClassTotalResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.NonMovingRowResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.NonMovingQueries.ClassTotal;
import com.setupsworks.marunthagam.modules.inventory.repository.NonMovingQueries.Row;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface NonMovingMapper {

    @Mapping(target = "onHand", source = "row.onHand", qualifiedByName = "plain")
    @Mapping(target = "value", source = "row.value", qualifiedByName = "two")
    @Mapping(target = "lastSale", source = "lastSale")
    @Mapping(target = "soldInWindow", source = "sold", qualifiedByName = "plain")
    @Mapping(target = "daysOfCover", source = "cover", qualifiedByName = "plain")
    NonMovingRowResponse toRow(Row row, long daysHeld, LocalDate lastSale, Long daysSinceLastSale, BigDecimal sold, BigDecimal cover);

    @Mapping(target = "value", qualifiedByName = "two")
    NonMovingClassTotalResponse toClassTotal(ClassTotal total);
}
