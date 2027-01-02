package com.setupsworks.marunthagam.modules.inventory.mapper;

import com.setupsworks.marunthagam.modules.inventory.domain.StockLocationMove;
import com.setupsworks.marunthagam.modules.inventory.dto.response.LocationMoveResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.LocationStockLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.LocationStockTotalResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.LocationStockQueries.LocationTotal;
import com.setupsworks.marunthagam.modules.inventory.repository.LocationStockQueries.Row;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface LocationStockMapper {

    @Mapping(target = "qty", source = "qty", qualifiedByName = "four")
    LocationStockLineResponse toLine(Row row);

    @Mapping(target = "qty", source = "qty", qualifiedByName = "four")
    LocationStockTotalResponse toTotal(LocationTotal total);

    @Mapping(target = "qty", source = "move.qty", qualifiedByName = "four")
    LocationMoveResponse toMove(StockLocationMove move, String batchNo);
}
