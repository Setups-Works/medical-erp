package com.setupsworks.marunthagam.modules.inventory.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.inventory.domain.LowStockState;
import com.setupsworks.marunthagam.modules.inventory.dto.response.LowStockLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.LowStockSummaryResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ReorderLevelResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderLevelQueries.Counts;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderLevelQueries.Level;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderLevelQueries.LowRow;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface ReorderLevelMapper {

    @Mapping(target = "minQty", source = "minQty", qualifiedByName = "four")
    @Mapping(target = "maxQty", source = "maxQty", qualifiedByName = "four")
    @Mapping(target = "reorderQty", source = "reorderQty", qualifiedByName = "four")
    ReorderLevelResponse toLevel(Level level);

    @Mapping(target = "onHandQty", source = "row.onHand", qualifiedByName = "four")
    @Mapping(target = "minQty", source = "row.minQty", qualifiedByName = "four")
    @Mapping(target = "maxQty", source = "row.maxQty", qualifiedByName = "four")
    @Mapping(target = "reorderQty", source = "row.reorderQty", qualifiedByName = "four")
    @Mapping(target = "suggestedOrderQty", source = "suggested", qualifiedByName = "four")
    LowStockLineResponse toLow(LowRow row, BigDecimal suggested, LowStockState state);

    @Mapping(target = "lowCount", source = "low")
    @Mapping(target = "outCount", source = "out")
    @Mapping(target = "levelsSetCount", source = "levelsSet")
    LowStockSummaryResponse toSummary(Counts counts);
}
