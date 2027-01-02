package com.setupsworks.marunthagam.modules.inventory.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.inventory.dto.response.StockAvailabilityResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockReservationBranchResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockReservationResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.StockReservationQueries.Availability;
import com.setupsworks.marunthagam.modules.inventory.repository.StockReservationQueries.Row;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface StockReservationMapper {

    StockReservationBranchResponse toBranch(BranchSummary branch);

    @Mapping(target = "qty", source = "row.qty", qualifiedByName = "plain")
    @Mapping(target = "onHand", source = "row.onHand", qualifiedByName = "plain")
    @Mapping(target = "reservedTotal", source = "row.reserved", qualifiedByName = "plain")
    @Mapping(target = "reservedAt", source = "row.createdAt")
    @Mapping(target = "status", source = "shownStatus")
    @Mapping(target = "releaseReason", source = "shownReason")
    @Mapping(target = "available", source = "free", qualifiedByName = "plain")
    StockReservationResponse toResponse(Row row, String shownStatus, String shownReason, BigDecimal free, boolean overReserved);

    @Mapping(target = "onHand", source = "stock.onHand", qualifiedByName = "plain")
    @Mapping(target = "reserved", source = "stock.reserved", qualifiedByName = "plain")
    @Mapping(target = "available", source = "free", qualifiedByName = "plain")
    StockAvailabilityResponse toAvailability(Availability stock, BigDecimal free, boolean overReserved);
}
