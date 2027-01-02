package com.setupsworks.marunthagam.modules.inventory.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.inventory.dto.response.DamagedLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.DamagedTotalsResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.DamagedStockQueries.Row;
import com.setupsworks.marunthagam.modules.inventory.repository.DamagedStockQueries.Totals;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface DamagedStockMapper {

    @Mapping(target = "damagedQty", source = "row.damagedQty", qualifiedByName = "four")
    @Mapping(target = "claimedQty", source = "row.claimedQty", qualifiedByName = "four")
    @Mapping(target = "unclaimedQty", source = "row.unclaimedQty", qualifiedByName = "four")
    @Mapping(target = "unitCost", source = "unitCost", qualifiedByName = "four")
    @Mapping(target = "value", source = "value", qualifiedByName = "four")
    DamagedLineResponse toLine(Row row, BigDecimal unitCost, BigDecimal value);

    @Mapping(target = "damagedQty", source = "damagedQty", qualifiedByName = "four")
    @Mapping(target = "unclaimedQty", source = "unclaimedQty", qualifiedByName = "four")
    @Mapping(target = "value", source = "value", qualifiedByName = "four")
    DamagedTotalsResponse toTotals(Totals totals);
}
