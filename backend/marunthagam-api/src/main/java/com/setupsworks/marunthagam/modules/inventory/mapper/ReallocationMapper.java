package com.setupsworks.marunthagam.modules.inventory.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.inventory.dto.response.ReallocationSuggestionResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.ReallocationQueries.Stock;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface ReallocationMapper {

    @Mapping(target = "id", expression = "java(stock.branchId() + \":\" + to.id() + \":\" + stock.itemId())")
    @Mapping(target = "fromBranchId", source = "stock.branchId")
    @Mapping(target = "fromBranchName", source = "fromBranchName")
    @Mapping(target = "toBranchId", source = "to.id")
    @Mapping(target = "toBranchName", source = "to.name")
    @Mapping(target = "itemId", source = "stock.itemId")
    @Mapping(target = "itemName", source = "stock.itemName")
    @Mapping(target = "qty", source = "qty", qualifiedByName = "plain")
    @Mapping(target = "onHandFrom", source = "stock.onHand", qualifiedByName = "plain")
    @Mapping(target = "onHandTo", source = "heldThere", qualifiedByName = "plain")
    @Mapping(target = "soldPerDayTo", source = "perDayThere", qualifiedByName = "two")
    @Mapping(target = "earliestExpiry", source = "stock.earliestExpiry")
    ReallocationSuggestionResponse toSuggestion(Stock stock, String fromBranchName, BranchSummary to, boolean toWarehouse, String reason,
            BigDecimal qty, BigDecimal heldThere, BigDecimal perDayThere, long daysToExpiry);
}
