package com.setupsworks.marunthagam.modules.purchase.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.purchase.dto.response.PriceHistoryResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PriceItemSummaryResponse;
import com.setupsworks.marunthagam.modules.purchase.repository.PriceAnalysisRepository.HistoryRow;
import com.setupsworks.marunthagam.modules.purchase.repository.PriceAnalysisRepository.ItemRow;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface PriceAnalysisMapper {

    @Mapping(target = "lowestRate", source = "row.lowestRate", qualifiedByName = "four")
    @Mapping(target = "highestRate", source = "row.highestRate", qualifiedByName = "four")
    @Mapping(target = "latestRate", source = "row.latestRate", qualifiedByName = "four")
    @Mapping(target = "previousRate", source = "row.previousRate", qualifiedByName = "four")
    @Mapping(target = "changePct", source = "change", qualifiedByName = "four")
    PriceItemSummaryResponse toItem(ItemRow row, BigDecimal change);

    @Mapping(target = "rate", source = "row.rate", qualifiedByName = "four")
    @Mapping(target = "qty", source = "row.qty", qualifiedByName = "four")
    @Mapping(target = "previousRate", source = "row.previousRate", qualifiedByName = "four")
    @Mapping(target = "changePct", source = "change", qualifiedByName = "four")
    PriceHistoryResponse toHistory(HistoryRow row, BigDecimal change);
}
