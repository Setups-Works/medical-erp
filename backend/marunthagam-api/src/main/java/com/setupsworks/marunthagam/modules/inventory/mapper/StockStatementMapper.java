package com.setupsworks.marunthagam.modules.inventory.mapper;

import com.setupsworks.marunthagam.modules.inventory.dto.response.StockStatementRowResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockStatementTotalsResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStatementQueries.Row;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStatementQueries.Totals;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface StockStatementMapper {

    @Mapping(target = "opening", source = "opening", qualifiedByName = "four")
    @Mapping(target = "purchase", source = "purchase", qualifiedByName = "four")
    @Mapping(target = "purchaseReturn", source = "purchaseReturn", qualifiedByName = "four")
    @Mapping(target = "sales", source = "sales", qualifiedByName = "four")
    @Mapping(target = "salesReturn", source = "salesReturn", qualifiedByName = "four")
    @Mapping(target = "free", source = "free", qualifiedByName = "four")
    @Mapping(target = "other", source = "other", qualifiedByName = "four")
    @Mapping(target = "closing", source = "closing", qualifiedByName = "four")
    StockStatementRowResponse toRow(Row row);

    @Mapping(target = "opening", source = "opening", qualifiedByName = "four")
    @Mapping(target = "purchase", source = "purchase", qualifiedByName = "four")
    @Mapping(target = "purchaseReturn", source = "purchaseReturn", qualifiedByName = "four")
    @Mapping(target = "sales", source = "sales", qualifiedByName = "four")
    @Mapping(target = "salesReturn", source = "salesReturn", qualifiedByName = "four")
    @Mapping(target = "free", source = "free", qualifiedByName = "four")
    @Mapping(target = "other", source = "other", qualifiedByName = "four")
    @Mapping(target = "closing", source = "closing", qualifiedByName = "four")
    StockStatementTotalsResponse toTotals(Totals totals);
}
