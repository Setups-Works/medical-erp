package com.setupsworks.marunthagam.modules.accounting.mapper;

import com.setupsworks.marunthagam.modules.accounting.domain.YearClosing;
import com.setupsworks.marunthagam.modules.accounting.domain.YearClosingLedger;
import com.setupsworks.marunthagam.modules.accounting.domain.YearClosingStock;
import com.setupsworks.marunthagam.modules.accounting.dto.response.YearClosingResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.YearResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYears.Year;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
@Mapper(uses = AmountText.class)
public interface YearClosingMapper {

    @Mapping(target = "id", source = "year.id")
    @Mapping(target = "status", source = "year.status")
    @Mapping(target = "version", source = "year.version")
    @Mapping(target = "startDate", source = "year.start")
    @Mapping(target = "endDate", source = "year.end")
    YearResponse toYear(Year year, boolean ended, boolean hasNext, boolean canClose, String closeBlocker,
            boolean canReopen, YearClosing closing);

    @Mapping(target = "income", qualifiedByName = "twoDecimals")
    @Mapping(target = "expense", qualifiedByName = "twoDecimals")
    @Mapping(target = "netProfit", qualifiedByName = "twoDecimals")
    @Mapping(target = "stockValue", qualifiedByName = "twoDecimals")
    YearResponse.Closing toClosing(YearClosing closing);

    @Mapping(target = "balance", expression = "java(AmountText.two(line.getBalance().abs()))")
    @Mapping(target = "side", expression = "java(AmountText.side(line.getBalance()))")
    @Mapping(target = "yearMovement", source = "movement", qualifiedByName = "twoDecimals")
    YearClosingResponse.Ledger toLedger(YearClosingLedger line);

    @Mapping(target = "qty", qualifiedByName = "threeDecimals")
    @Mapping(target = "value", qualifiedByName = "twoDecimals")
    YearClosingResponse.Stock toStock(YearClosingStock line);
}
